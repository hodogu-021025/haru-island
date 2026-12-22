package com.haruisland.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.auth.domain.AvatarCatalog;
import com.haruisland.auth.domain.User;
import com.haruisland.auth.dto.AvatarRequest;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.auth.service.MeService;
import com.haruisland.auth.service.TokenIssuer;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.TestUsers;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/** 아바타 캐릭터·펫 (specs/auth.md "아바타 캐릭터·펫"). 회원은 번호를 고정하지 않고 저장해서 다른 테스트와 겹치지 않는다. */
@IntegrationTest
class AvatarApiTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    private final List<Long> userIds = new ArrayList<>();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    TokenIssuer tokenIssuer;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    AuthFacade authFacade;

    @Autowired
    MeService meService;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    StringRedisTemplate redisTemplate;

    @AfterEach
    void deleteUsers() {
        TestUsers.delete(jdbcTemplate, redisTemplate, userIds);
    }

    @Test
    @DisplayName("고른 적이 없으면 내 정보에 기본 캐릭터와 펫 없음이 나온다")
    void defaultAvatarInMe() throws Exception {
        long userId = newUser();

        perform(get("/api/me"), userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatar.character").value("character-male-a"))
                .andExpect(jsonPath("$.avatar.pet").value(Matchers.nullValue()));
    }

    @Test
    @DisplayName("캐릭터와 펫을 바꾸면 200으로 돌려주고, 내 정보와 AuthFacade에도 바뀐 값이 나온다")
    void changesAvatar() throws Exception {
        long userId = newUser();
        own(userId, "character-robot", "animal-dog");

        change(userId, "{\"character\":\"character-robot\",\"pet\":\"animal-dog\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.character").value("character-robot"))
                .andExpect(jsonPath("$.pet").value("animal-dog"))
                .andExpect(jsonPath("$.length()").value(2));

        perform(get("/api/me"), userId)
                .andExpect(jsonPath("$.avatar.character").value("character-robot"))
                .andExpect(jsonPath("$.avatar.pet").value("animal-dog"));
        assertThat(authFacade.findAvatar(userId)).isEqualTo(new AvatarLook("character-robot", "animal-dog"));
    }

    @Test
    @DisplayName("펫을 null로 보내면 펫을 없앤다")
    void removesPet() throws Exception {
        long userId = newUser();
        own(userId, "character-female-b", "animal-cat");
        change(userId, "{\"character\":\"character-female-b\",\"pet\":\"animal-cat\"}")
                .andExpect(status().isOk());

        change(userId, "{\"character\":\"character-female-b\",\"pet\":null}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pet").value(Matchers.nullValue()));
        assertThat(authFacade.findAvatar(userId)).isEqualTo(new AvatarLook("character-female-b", null));
    }

    @Test
    @DisplayName("목록에 없는 캐릭터·펫, 빠진 캐릭터는 400이고 입력칸 이름과 한국어 문구를 준다")
    void rejectsUnknownNames() throws Exception {
        long userId = newUser();

        change(userId, "{\"character\":\"character-oobi\",\"pet\":null}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("character"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("고를 수 없는 캐릭터입니다"));
        change(userId, "{\"character\":\"character-male-b\",\"pet\":\"animal-dragon\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("pet"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("고를 수 없는 펫입니다"));
        change(userId, "{\"pet\":\"animal-dog\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("character"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("캐릭터를 골라 주세요"));

        assertThat(authFacade.findAvatar(userId)).isEqualTo(new AvatarLook("character-male-a", null));
    }

    @Test
    @DisplayName("기본 캐릭터 두 개(남자 A, 여자 A)와 펫 없음은 뽑지 않아도 쓴다")
    void freeCharactersNeedNoDraw() throws Exception {
        long userId = newUser();

        change(userId, "{\"character\":\"character-female-a\",\"pet\":null}").andExpect(status().isOk());
        change(userId, "{\"character\":\"character-male-a\",\"pet\":null}").andExpect(status().isOk());
    }

    @Test
    @DisplayName("뽑지 않은 캐릭터나 펫이 하나라도 있으면 403이고 아무것도 바뀌지 않는다. 남이 가진 것도 마찬가지다")
    void rejectsNotOwned() throws Exception {
        long userId = newUser();
        own(userId, "character-robot");
        own(newUser(), "animal-dog");

        change(userId, "{\"character\":\"character-knight\",\"pet\":null}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AVATAR_NOT_OWNED"));
        change(userId, "{\"character\":\"character-robot\",\"pet\":\"animal-dog\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AVATAR_NOT_OWNED"));

        assertThat(authFacade.findAvatar(userId)).isEqualTo(new AvatarLook("character-male-a", null));
    }

    @Test
    @DisplayName("지금 쓰는 캐릭터는 보유 기록이 없어도 그대로 두고 펫만 바꿀 수 있다")
    void keepsCurrentLookWithoutOwning() throws Exception {
        long userId = newUser();
        own(userId, "animal-dog");
        jdbcTemplate.update("UPDATE users SET avatar_character = 'character-robot' WHERE id = ?", userId);

        change(userId, "{\"character\":\"character-robot\",\"pet\":\"animal-dog\"}")
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("로그인하지 않으면 401")
    void requiresLogin() throws Exception {
        mockMvc.perform(put("/api/me/avatar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"character\":\"character-robot\",\"pet\":null}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("없는 회원의 아바타는 기본 캐릭터와 펫 없음이다")
    void unknownUserHasDefaultAvatar() {
        assertThat(authFacade.findAvatar(Long.MAX_VALUE)).isEqualTo(new AvatarLook("character-male-a", null));
    }

    @Test
    @DisplayName("DB 제약: 캐릭터·펫 이름 모양이 다르면 저장되지 않는다")
    void databaseChecksNameShape() {
        long userId = newUser();

        assertThatThrownBy(
                        () -> jdbcTemplate.update("UPDATE users SET avatar_character = 'robot' WHERE id = ?", userId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_users_avatar_character");
        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE users SET avatar_pet = 'dog' WHERE id = ?", userId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_users_avatar_pet");
        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE users SET avatar_character = NULL WHERE id = ?", userId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("고를 수 있는 이름은 모두 DB 제약(이름 모양)을 통과한다. 목록에 모양이 다른 이름을 넣으면 여기서 걸린다")
    void everyCatalogNamePassesDatabaseChecks() {
        long userId = newUser();

        for (String character : AvatarCatalog.CHARACTERS) {
            jdbcTemplate.update("UPDATE users SET avatar_character = ? WHERE id = ?", character, userId);
        }
        for (String pet : AvatarCatalog.PETS) {
            jdbcTemplate.update("UPDATE users SET avatar_pet = ? WHERE id = ?", pet, userId);
        }
        assertThat(AvatarCatalog.CHARACTERS).hasSize(20);
        assertThat(AvatarCatalog.PETS).hasSize(24);
    }

    @Test
    @DisplayName("아바타를 바꿔도 회원 행의 다른 컬럼은 쓰지 않는다: 읽어 둔 뒤 다른 곳에서 바뀐 값을 되돌리지 않는다")
    void changingAvatarKeepsOtherColumns() {
        long userId = newUser();
        own(userId, "character-robot");
        String renamed = "닉바뀜" + SEQ.incrementAndGet();

        transactionTemplate.executeWithoutResult(status -> {
            meService.changeAvatar(userId, new AvatarRequest("character-robot", null));
            // 아바타를 바꾸는 사이 다른 곳(정지·탈퇴 등)에서 이 행을 고친 것과 같다. 엔티티는 옛 닉네임을 들고 있다.
            jdbcTemplate.update("UPDATE users SET nickname = ? WHERE id = ?", renamed, userId);
        });

        assertThat(jdbcTemplate.queryForObject("SELECT nickname FROM users WHERE id = ?", String.class, userId))
                .isEqualTo(renamed);
        assertThat(authFacade.findAvatar(userId)).isEqualTo(new AvatarLook("character-robot", null));
    }

    private void own(long userId, String... modelNames) {
        TestUsers.ownAvatarItems(jdbcTemplate, userId, modelNames);
    }

    private long newUser() {
        long userId = userRepository
                .saveAndFlush(User.signUpWithGoogle("아바타" + SEQ.incrementAndGet()))
                .getId();
        userIds.add(userId);
        return userId;
    }

    private ResultActions change(long userId, String body) throws Exception {
        return perform(
                put("/api/me/avatar").contentType(MediaType.APPLICATION_JSON).content(body), userId);
    }

    private ResultActions perform(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request, long userId)
            throws Exception {
        String token = tokenIssuer.issueAccessToken(userId, Role.USER, "family").value();
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }
}
