package com.haruisland.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.chat.config.WarningProperties;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

/** 내 경고 보기·확인 API (specs/admin.md {@code GET /api/me/warnings}, {@code POST /api/me/warnings/{id}/confirm}). */
@IntegrationTest
@Transactional
class MyWarningApiTest {

    private static final AtomicLong NICKNAMES = new AtomicLong();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    EntityManager entityManager;

    @Autowired
    WarningProperties warningProperties;

    long me;
    long other;

    @BeforeEach
    void createUsers() {
        me = insertUser();
        other = insertUser();
    }

    @Test
    @DisplayName("내 경고를 최근 것부터 준다. 사유가 보이고, 아직 확인하지 않았으면 확인 시각이 없다")
    void listsMyWarnings() throws Exception {
        long older = insertWarning(me, "욕설");
        long newer = insertWarning(me, "도배");

        list("").andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(newer))
                .andExpect(jsonPath("$.items[0].reason").value("도배"))
                .andExpect(jsonPath("$.items[0].confirmedAt").doesNotExist())
                .andExpect(jsonPath("$.items[1].id").value(older));
    }

    @Test
    @DisplayName("누가 신고했는지 알 수 있는 값은 주지 않는다 (신고한 사람에게 보복할 수 있다)")
    void doesNotLeakWhoReported() throws Exception {
        insertWarning(me, "욕설");

        list("").andExpect(jsonPath("$.items[0].reportId").doesNotExist())
                .andExpect(jsonPath("$.items[0].userId").doesNotExist());
    }

    @Test
    @DisplayName("자동 정지 기준(몇 번에 며칠)을 함께 준다. 받은 경고가 없어도 준다 (받은 경고 창이 알려 준다)")
    void tellsWhenWarningsLeadToSuspension() throws Exception {
        list("").andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.suspendAfter").value(warningProperties.suspendAfter()))
                .andExpect(jsonPath("$.suspendDays")
                        .value((int) warningProperties.suspendFor().toDays()));
    }

    @Test
    @DisplayName("unconfirmed=true면 아직 확인하지 않은 것만 준다 (로그인 후 배너)")
    void listsOnlyUnconfirmed() throws Exception {
        long unconfirmed = insertWarning(me, "욕설");
        insertConfirmedWarning(me, "예전에 확인한 것");

        list("?unconfirmed=true")
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(unconfirmed));

        // 거르지 않으면 둘 다 나온다.
        list("").andExpect(jsonPath("$.items.length()").value(2));
    }

    @Test
    @DisplayName("남의 경고는 내 목록에 나오지 않는다")
    void hidesOthersWarnings() throws Exception {
        insertWarning(other, "남의 경고");

        list("").andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    @DisplayName("확인을 누르면 확인 시각이 남는다. 경고가 없어지지는 않는다")
    void confirms() throws Exception {
        long warningId = insertWarning(me, "욕설");

        confirm(me, warningId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(warningId))
                .andExpect(jsonPath("$.confirmedAt").exists());

        // 롤백하는 테스트라 바뀐 엔티티가 아직 DB에 쓰이지 않았다. SQL로 확인하기 전에 내보낸다.
        entityManager.flush();
        assertThat(confirmedAtOf(warningId)).isNotNull();
        assertThat(countOf(me)).isEqualTo(1);
        // 확인은 배너를 닫은 것일 뿐이라 배너 목록에서만 빠진다.
        list("?unconfirmed=true").andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    @DisplayName("두 번 눌러도 확인 시각은 처음 누른 때 그대로다 (탭 두 개에서 눌릴 수 있다)")
    void confirmTwiceKeepsFirstTime() throws Exception {
        long warningId = insertWarning(me, "욕설");

        String first = confirm(me, warningId).andReturn().getResponse().getContentAsString();

        confirm(me, warningId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmedAt").value(confirmedAtIn(first)));
    }

    @Test
    @DisplayName("남의 경고는 없는 경고와 같은 404다 (403으로 나누면 남이 경고받았는지 알아낼 수 있다)")
    void cannotConfirmOthersWarning() throws Exception {
        long othersWarning = insertWarning(other, "남의 경고");

        confirm(me, othersWarning)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        entityManager.flush();
        assertThat(confirmedAtOf(othersWarning)).isNull();
    }

    private ResultActions list(String query) throws Exception {
        return mockMvc.perform(get("/api/me/warnings" + query).with(loggedInAs(me)));
    }

    private ResultActions confirm(long userId, long warningId) throws Exception {
        return mockMvc.perform(post("/api/me/warnings/{id}/confirm", warningId).with(loggedInAs(userId)));
    }

    private static RequestPostProcessor loggedInAs(long userId) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, Role.USER), null, List.of(new SimpleGrantedAuthority(Role.USER.authority()))));
    }

    /** 응답 JSON에서 확인 시각만 꺼낸다. 두 번째 확인이 같은 값을 주는지 견주는 데 쓴다. */
    private static String confirmedAtIn(String json) {
        return com.jayway.jsonpath.JsonPath.read(json, "$.confirmedAt");
    }

    private long insertUser() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "경고" + NICKNAMES.incrementAndGet());
    }

    /** 경고 하나. {@code warnings.report_id}가 유니크라 경고마다 신고가 하나씩 있어야 한다. */
    private long insertWarning(long userId, String reason) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO warnings (user_id, report_id, reason, created_at, updated_at)"
                        + " VALUES (?, ?, ?, now(), now()) RETURNING id",
                Long.class,
                userId,
                insertResolvedReport(userId),
                reason);
    }

    private long insertConfirmedWarning(long userId, String reason) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO warnings (user_id, report_id, reason, confirmed_at, created_at, updated_at)"
                        + " VALUES (?, ?, ?, now(), now(), now()) RETURNING id",
                Long.class,
                userId,
                insertResolvedReport(userId),
                reason);
    }

    /** 경고의 근거가 된, 이미 처리를 끝낸 신고. */
    private long insertResolvedReport(long targetId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO reports (reporter_id, target_type, target_id, reason, status,"
                        + " resolved_by, resolved_at, created_at, updated_at)"
                        + " VALUES (?, 'USER', ?, 'ABUSE', 'WARNED', ?, now(), now(), now()) RETURNING id",
                Long.class,
                insertUser(),
                targetId,
                insertUser());
    }

    private Timestamp confirmedAtOf(long warningId) {
        return jdbcTemplate.queryForObject(
                "SELECT confirmed_at FROM warnings WHERE id = ?", Timestamp.class, warningId);
    }

    private long countOf(long userId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM warnings WHERE user_id = ?", Long.class, userId);
    }
}
