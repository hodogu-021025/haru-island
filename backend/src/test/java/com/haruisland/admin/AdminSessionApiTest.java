package com.haruisland.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.Role;
import com.haruisland.common.security.WithAuthUser;
import com.haruisland.common.websocket.WsCloseReason;
import com.haruisland.island.IslandFacade;
import com.haruisland.support.IntegrationTest;
import com.haruisland.world.OnlineUser;
import com.haruisland.world.WorldFacade;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 관리자 현재 접속자·강제 접속 종료 API (specs/admin.md "현재 접속자", "강제 접속 종료"). 접속 상태는 world 기능의 메모리라 입구를 가짜로 두고, 실제
 * 연결을 합치고 끊는 규칙은 {@code WorldFacadeOnlineUsersTest}·{@code StompSessionRulesTest}가 본다.
 */
@IntegrationTest
class AdminSessionApiTest {

    private static final long ADMIN_ID = 10501;
    private static final long MEMBER_ID = 10502;
    private static final long WITHDRAWN_ID = 10503;
    private static final long LEAVING_ID = 10504;
    private static final long OFFLINE_ID = 10505;
    private static final List<Long> USER_IDS = List.of(ADMIN_ID, MEMBER_ID, WITHDRAWN_ID, LEAVING_ID, OFFLINE_ID);

    private static final long ISLAND_ID = 3;
    private static final long DELETED_ISLAND_ID = 4;
    private static final Instant EARLIER = Instant.parse("2026-12-22T01:02:41Z");
    private static final Instant LATER = Instant.parse("2026-12-22T01:15:00Z");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoBean
    WorldFacade worldFacade;

    @MockitoBean
    IslandFacade islandFacade;

    @BeforeEach
    void setUp() {
        insertUser(ADMIN_ID, "접속관리자", "ADMIN");
        insertUser(MEMBER_ID, "접속하루", "USER");
        insertUser(LEAVING_ID, "접속별", "USER");
        insertUser(OFFLINE_ID, "접속없음", "USER");
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, withdrawn_at, created_at, updated_at)"
                        + " OVERRIDING SYSTEM VALUE VALUES (?, NULL, 'USER', 'WITHDRAWN', now(), now(), now())"
                        + " ON CONFLICT (id) DO NOTHING",
                WITHDRAWN_ID);
    }

    @AfterEach
    void cleanUp() {
        // 이 테스트는 실제로 커밋하므로 넣은 행을 직접 지운다.
        jdbcTemplate.update("DELETE FROM admin_actions WHERE admin_id = ?", ADMIN_ID);
        jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?, ?, ?, ?)", USER_IDS.toArray());
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("최근 연결한 사람부터, 연결이 끊긴 사람은 맨 뒤로 닉네임·섬 이름과 함께 보여 준다")
    void listsOnlineUsers() throws Exception {
        given(worldFacade.onlineUsers())
                .willReturn(List.of(
                        new OnlineUser(LEAVING_ID, DELETED_ISLAND_ID, false, null),
                        new OnlineUser(ADMIN_ID, null, true, EARLIER),
                        new OnlineUser(WITHDRAWN_ID, null, false, null),
                        new OnlineUser(MEMBER_ID, ISLAND_ID, true, LATER)));
        given(islandFacade.islandNames(anyCollection())).willReturn(Map.of(ISLAND_ID, "노을섬"));

        mockMvc.perform(get("/api/admin/sessions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(4))
                .andExpect(jsonPath("$.items[0].userId").value(MEMBER_ID))
                .andExpect(jsonPath("$.items[0].nickname").value("접속하루"))
                .andExpect(jsonPath("$.items[0].islandId").value(ISLAND_ID))
                .andExpect(jsonPath("$.items[0].islandName").value("노을섬"))
                .andExpect(jsonPath("$.items[0].connected").value(true))
                .andExpect(jsonPath("$.items[0].connectedAt").value("2026-12-22T01:15:00Z"))
                .andExpect(jsonPath("$.items[1].userId").value(ADMIN_ID))
                .andExpect(jsonPath("$.items[1].islandId").doesNotExist())
                .andExpect(jsonPath("$.items[1].islandName").doesNotExist())
                .andExpect(jsonPath("$.items[2].userId").value(WITHDRAWN_ID))
                .andExpect(jsonPath("$.items[2].nickname").value("탈퇴한 사용자"))
                .andExpect(jsonPath("$.items[2].connected").value(false))
                .andExpect(jsonPath("$.items[2].connectedAt").doesNotExist())
                .andExpect(jsonPath("$.items[3].userId").value(LEAVING_ID))
                .andExpect(jsonPath("$.items[3].islandId").value(DELETED_ISLAND_ID))
                .andExpect(jsonPath("$.items[3].islandName").doesNotExist());
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("아무도 접속해 있지 않으면 빈 목록이다")
    void emptyList() throws Exception {
        given(worldFacade.onlineUsers()).willReturn(List.of());

        mockMvc.perform(get("/api/admin/sessions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("접속해 있는 회원을 끊으면 204이고, 사유 없이 이력이 남고, 커밋된 뒤 4008로 끊는다")
    void forceDisconnects() throws Exception {
        given(worldFacade.isOnline(MEMBER_ID)).willReturn(true);

        mockMvc.perform(delete("/api/admin/sessions/{userId}", MEMBER_ID)).andExpect(status().isNoContent());

        assertThat(actions()).containsExactly("FORCE_DISCONNECT:USER:" + MEMBER_ID + ":");
        verify(worldFacade).disconnect(MEMBER_ID, WsCloseReason.FORCE_DISCONNECTED);
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("관리자 자신도 끊을 수 있다")
    void forceDisconnectsSelf() throws Exception {
        given(worldFacade.isOnline(ADMIN_ID)).willReturn(true);

        mockMvc.perform(delete("/api/admin/sessions/{userId}", ADMIN_ID)).andExpect(status().isNoContent());

        verify(worldFacade).disconnect(ADMIN_ID, WsCloseReason.FORCE_DISCONNECTED);
    }

    @Test
    @WithAuthUser(userId = ADMIN_ID, role = Role.ADMIN)
    @DisplayName("접속해 있지 않으면 404 NOT_FOUND이고, 이력도 남기지 않고 끊지도 않는다")
    void notOnline() throws Exception {
        given(worldFacade.isOnline(OFFLINE_ID)).willReturn(false);

        mockMvc.perform(delete("/api/admin/sessions/{userId}", OFFLINE_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        assertThat(actions()).isEmpty();
        verify(worldFacade, never()).disconnect(any(), any());
    }

    @Test
    @WithAuthUser(userId = MEMBER_ID, role = Role.USER)
    @DisplayName("관리자가 아니면 목록을 보거나 끊을 수 없다")
    void requiresAdmin() throws Exception {
        given(worldFacade.isOnline(OFFLINE_ID)).willReturn(true);

        mockMvc.perform(get("/api/admin/sessions")).andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/admin/sessions/{userId}", OFFLINE_ID)).andExpect(status().isForbidden());

        verify(worldFacade, never()).disconnect(any(), any());
    }

    private List<String> actions() {
        return jdbcTemplate.queryForList(
                "SELECT action_type || ':' || target_type || ':' || target_id || ':' || coalesce(reason, '')"
                        + " FROM admin_actions WHERE admin_id = ? ORDER BY id",
                String.class,
                ADMIN_ID);
    }

    private void insertUser(long id, String nickname, String role) {
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at)"
                        + " OVERRIDING SYSTEM VALUE VALUES (?, ?, ?, 'ACTIVE', now(), now()) ON CONFLICT (id) DO NOTHING",
                id,
                nickname,
                role);
    }
}
