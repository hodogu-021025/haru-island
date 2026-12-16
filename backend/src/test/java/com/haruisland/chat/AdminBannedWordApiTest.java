package com.haruisland.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.chat.service.BannedWordFilter;
import com.haruisland.chat.service.BannedWordService;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * 관리자 금칙어 API (specs/admin.md {@code GET · POST /api/admin/banned-words}, {@code DELETE
 * /api/admin/banned-words/{id}}).
 *
 * <p>등록·삭제가 <b>커밋된 뒤</b> 메모리의 목록을 다시 읽는지 봐야 하므로 이 테스트는 트랜잭션으로 감싸지 않는다. 넣은 행은 {@code @AfterEach}에서
 * 지우고, 메모리의 목록도 다시 읽혀 둔다. 그러지 않으면 뒤에 도는 다른 테스트의 메시지가 가려진다.
 */
@IntegrationTest
class AdminBannedWordApiTest {

    private static final AtomicLong NICKNAMES = new AtomicLong();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    BannedWordService bannedWordService;

    @Autowired
    ChatFacade chatFacade;

    @Autowired
    BannedWordFilter bannedWordFilter;

    @Autowired
    TransactionTemplate transactionTemplate;

    /** 이 테스트가 만든 회원. 끝나면 이 회원들이 남긴 것을 모두 지운다. */
    final List<Long> users = new ArrayList<>();

    long admin;

    @BeforeEach
    void createAdmin() {
        admin = insertUser("ADMIN");
    }

    @AfterEach
    void cleanUp() {
        for (long userId : users) {
            jdbcTemplate.update("DELETE FROM admin_actions WHERE admin_id = ?", userId);
            jdbcTemplate.update("DELETE FROM banned_words WHERE created_by = ?", userId);
        }
        bannedWordFilter.reload();
        for (long userId : users) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    @Test
    @DisplayName("등록하면 앞뒤 공백을 빼고 소문자로 저장하고, 이력을 남기고, 바로 다음 메시지부터 가린다")
    void registers() throws Exception {
        long id = idOf(register(admin, Role.ADMIN, "  TestBadWord ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.word").value("testbadword"))
                .andExpect(jsonPath("$.createdBy").value(admin))
                .andExpect(jsonPath("$.createdAt").isString()));

        assertThat(words()).containsExactly("testbadword");
        assertThat(actions()).containsExactly("BANNED_WORD_ADD:" + id + ":testbadword");
        // 커밋된 뒤 메모리의 목록을 다시 읽었다. 서버를 다시 띄우지 않아도 가려진다.
        assertThat(bannedWordFilter.mask("이건 TESTBADWORD 입니다")).isEqualTo("이건 *** 입니다");
    }

    @Test
    @DisplayName("50자까지 받는다")
    void acceptsMaxLength() throws Exception {
        register(admin, Role.ADMIN, "가".repeat(50)).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("목록은 단어 순이다")
    void listsInWordOrder() throws Exception {
        register(admin, Role.ADMIN, "testzebra").andExpect(status().isCreated());
        register(admin, Role.ADMIN, "testapple").andExpect(status().isCreated());

        String body = mockMvc.perform(get("/api/admin/banned-words").with(loggedInAs(admin, Role.ADMIN)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        // 기본 금칙어가 들어 있을 수 있어 이 테스트가 넣은 것만 골라서 본다.
        List<String> mine = JsonPath.read(body, "$.items[?(@.createdBy == " + admin + ")].word");
        assertThat(mine).containsExactly("testapple", "testzebra");
    }

    @Test
    @DisplayName("이미 등록된 말은 대소문자와 앞뒤 공백이 달라도 409 CONFLICT 이고 하나만 남는다")
    void rejectsDuplicate() throws Exception {
        register(admin, Role.ADMIN, "testdup").andExpect(status().isCreated());

        register(admin, Role.ADMIN, " TESTDUP ")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        assertThat(words()).containsExactly("testdup");
        assertThat(actions()).hasSize(1);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidWords")
    @DisplayName("받을 수 없는 말은 400 INVALID_INPUT 이고 저장하지 않는다")
    void rejectsInvalidWords(String name, String word) throws Exception {
        register(admin, Role.ADMIN, word)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));

        assertThat(words()).isEmpty();
        assertThat(actions()).isEmpty();
    }

    static Stream<Arguments> invalidWords() {
        return Stream.of(
                Arguments.of("값 없음", null),
                Arguments.of("빈 값", ""),
                Arguments.of("공백만", "   "),
                Arguments.of("51자", "가".repeat(51)),
                // 소문자로 바꾸면 한 글자가 두 글자가 된다. 받은 값으로 세면 50자라 통과하고 DB에서 막힌다.
                Arguments.of("소문자로 바꾸면 50자를 넘음", "İ".repeat(50)),
                Arguments.of("폭 없는 공백만 (U+200B)", "\u200B"),
                Arguments.of("줄바꿈 없는 공백만 (U+00A0)", "\u00A0"),
                Arguments.of("전각 공백만 (U+3000)", "\u3000"),
                Arguments.of("말 사이에 폭 없는 공백", "bad\u200Bword"),
                Arguments.of("글자 방향 바꾸기 (U+202E)", "bad\u202Eword"),
                Arguments.of("줄바꿈", "bad\nword"),
                Arguments.of("NUL", "bad\u0000word"));
    }

    @Test
    @DisplayName("지우면 이력을 남기고, 바로 다음 메시지부터 가리지 않는다. 다시 지우면 404")
    void deletes() throws Exception {
        long id = idOf(register(admin, Role.ADMIN, "testgone").andExpect(status().isCreated()));
        assertThat(bannedWordFilter.mask("testgone 입니다")).isEqualTo("*** 입니다");

        mockMvc.perform(delete("/api/admin/banned-words/{id}", id).with(loggedInAs(admin, Role.ADMIN)))
                .andExpect(status().isNoContent());

        assertThat(words()).isEmpty();
        // 행이 지워져도 무슨 말이었는지 이력에 남는다.
        assertThat(actions())
                .containsExactly("BANNED_WORD_ADD:" + id + ":testgone", "BANNED_WORD_DELETE:" + id + ":testgone");
        assertThat(bannedWordFilter.mask("testgone 입니다")).isEqualTo("testgone 입니다");

        mockMvc.perform(delete("/api/admin/banned-words/{id}", id).with(loggedInAs(admin, Role.ADMIN)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("등록한 금칙어는 다른 기능이 ChatFacade로 물을 때도 바로 걸린다 (가입할 때 닉네임 검사)")
    void facadeSeesRegisteredWord() throws Exception {
        assertThat(chatFacade.containsBannedWord("왕testnick1")).isFalse();

        long id = idOf(register(admin, Role.ADMIN, "testnick").andExpect(status().isCreated()));
        assertThat(chatFacade.containsBannedWord("왕TestNick1")).isTrue();
        assertThat(chatFacade.containsBannedWord("하루섬지기")).isFalse();

        mockMvc.perform(delete("/api/admin/banned-words/{id}", id).with(loggedInAs(admin, Role.ADMIN)))
                .andExpect(status().isNoContent());
        assertThat(chatFacade.containsBannedWord("왕TestNick1")).isFalse();
    }

    @Test
    @DisplayName("관리자가 아니면 403 이고 아무것도 바뀌지 않는다")
    void onlyAdmin() throws Exception {
        long user = insertUser("USER");
        long id = idOf(register(admin, Role.ADMIN, "testkeep").andExpect(status().isCreated()));

        mockMvc.perform(get("/api/admin/banned-words").with(loggedInAs(user, Role.USER)))
                .andExpect(status().isForbidden());
        register(user, Role.USER, "testnope").andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/admin/banned-words/{id}", id).with(loggedInAs(user, Role.USER)))
                .andExpect(status().isForbidden());

        assertThat(words()).containsExactly("testkeep");
    }

    @Test
    @DisplayName("두 요청이 동시에 같은 말을 등록해도 하나만 들어가고, 다른 쪽은 409 CONFLICT 다")
    void concurrentRegisterKeepsOne() throws Exception {
        List<String> outcomes = raceTwice(() -> {
            bannedWordService.register(admin, "testrace");
            return "OK";
        });

        // 먼저 거르는 쪽(existsByWord)에 걸리든 DB unique에 걸리든 응답은 같다.
        assertThat(outcomes).containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(words()).containsExactly("testrace");
        assertThat(actions()).hasSize(1);
    }

    @Test
    @DisplayName("등록이 되돌려지면 메모리의 목록에도 남지 않는다 (커밋 전에 다시 읽으면 없는 말이 계속 가려진다)")
    void rolledBackRegisterIsNotMasked() {
        transactionTemplate.executeWithoutResult(status -> {
            bannedWordService.register(admin, "testrollback");
            status.setRollbackOnly();
        });

        assertThat(words()).isEmpty();
        assertThat(chatFacade.containsBannedWord("testrollback")).isFalse();
    }

    @Test
    @DisplayName("삭제가 되돌려지면 메모리의 목록에서도 빠지지 않는다 (커밋 전에 다시 읽으면 있는 말이 안 가려진다)")
    void rolledBackDeleteIsStillMasked() throws Exception {
        long id = idOf(register(admin, Role.ADMIN, "teststays").andExpect(status().isCreated()));

        transactionTemplate.executeWithoutResult(status -> {
            bannedWordService.delete(admin, id);
            status.setRollbackOnly();
        });

        assertThat(words()).containsExactly("teststays");
        assertThat(chatFacade.containsBannedWord("teststays")).isTrue();
    }

    @Test
    @DisplayName("두 요청이 동시에 같은 금칙어를 지워도 한 번만 지우고, 다른 쪽은 404 NOT_FOUND 다 (500이 아니다)")
    void concurrentDeleteRecordsOnce() throws Exception {
        long id = idOf(register(admin, Role.ADMIN, "testtwice").andExpect(status().isCreated()));

        List<String> outcomes = raceTwice(() -> {
            bannedWordService.delete(admin, id);
            return "OK";
        });

        // 뒤의 요청은 앞의 것이 끝날 때까지 기다렸다가 "없음"을 본다. 잠그지 않으면 지울 행이 없다는 예외가 나서 여기까지 오지 못한다.
        assertThat(outcomes).containsExactlyInAnyOrder("OK", "NOT_FOUND");
        assertThat(words()).isEmpty();
        assertThat(actions())
                .containsExactly("BANNED_WORD_ADD:" + id + ":testtwice", "BANNED_WORD_DELETE:" + id + ":testtwice");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("blankWords")
    @DisplayName("비어 있는 말은 '금칙어를 입력해 주세요' 하나만 나간다 (두 검사가 함께 걸려 문구가 두 개 나가지 않는다)")
    void blankWordHasOneMessage(String name, String word) throws Exception {
        register(admin, Role.ADMIN, word)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("word"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("금칙어를 입력해 주세요"));
    }

    static Stream<Arguments> blankWords() {
        return Stream.of(
                Arguments.of("값 없음", null),
                Arguments.of("빈 값", ""),
                Arguments.of("공백만", "   "),
                Arguments.of("전각 공백만 (U+3000)", "\u3000"));
    }

    @Test
    @DisplayName("보이지 않는 글자만 있는 말도 문구가 하나만 나간다 (비어 있는 말과는 다른 문구다)")
    void invisibleWordHasOneMessage() throws Exception {
        register(admin, Role.ADMIN, "\u200B")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("금칙어는 50자 이하여야 하고, 보이지 않는 문자는 쓸 수 없습니다"));
    }

    /**
     * 같은 일을 두 스레드가 동시에 하게 하고 각각의 결과를 돌려준다. 성공하면 그 일이 돌려준 값, {@link BusinessException}이면 그 에러 코드다.
     *
     * <p>그 밖의 예외는 잡지 않는다. 500이 될 예외가 나면 테스트가 실패해야 한다.
     */
    private List<String> raceTwice(Callable<String> action) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                Callable<String> task = () -> {
                    ready.countDown();
                    start.await();
                    try {
                        return action.call();
                    } catch (BusinessException e) {
                        return e.getErrorCode().code();
                    }
                };
                results.add(executor.submit(task));
            }
            ready.await(5, TimeUnit.SECONDS);
            start.countDown();

            List<String> outcomes = new ArrayList<>();
            for (Future<String> result : results) {
                outcomes.add(result.get(10, TimeUnit.SECONDS));
            }
            return outcomes;
        } finally {
            executor.shutdownNow();
        }
    }

    /** 이 테스트의 관리자가 등록한 금칙어, 단어 순. */
    private List<String> words() {
        return jdbcTemplate.queryForList(
                "SELECT word FROM banned_words WHERE created_by = ? ORDER BY word", String.class, admin);
    }

    /** 이 테스트의 관리자가 남긴 금칙어 조치를 "종류:대상 id:사유"로. */
    private List<String> actions() {
        return jdbcTemplate.queryForList(
                "SELECT action_type || ':' || target_id || ':' || reason FROM admin_actions"
                        + " WHERE admin_id = ? AND target_type = 'BANNED_WORD' ORDER BY id",
                String.class,
                admin);
    }

    private ResultActions register(long userId, Role role, String word) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("word", word);
        return mockMvc.perform(post("/api/admin/banned-words")
                .with(loggedInAs(userId, role))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private static long idOf(ResultActions result) throws Exception {
        return JsonPath.<Number>read(result.andReturn().getResponse().getContentAsString(), "$.id")
                .longValue();
    }

    private static RequestPostProcessor loggedInAs(long userId, Role role) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, role), null, List.of(new SimpleGrantedAuthority(role.authority()))));
    }

    private long insertUser(String role) {
        long id = jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, ?, 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "금칙어담당" + NICKNAMES.incrementAndGet(),
                role);
        users.add(id);
        return id;
    }
}
