package com.haruisland.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.auth.domain.User;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.chat.service.BannedWordFilter;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.TestBannedWords;
import java.text.Normalizer;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 회원가입과 닉네임 중복 확인 (specs/auth.md).
 *
 * <p>가입은 실제로 커밋되므로 테스트마다 다른 이메일·닉네임을 쓴다. IP 호출 제한(1분 20회)에 서로 걸리지 않게 요청마다 다른 IP로 보낸다.
 */
@IntegrationTest
class SignupApiTest {

    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final String HASH = "$2a$10$abcdefghijklmnopqrstuuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    BannedWordFilter bannedWordFilter;

    // ---------------------------------------------------------------- 가입

    @Test
    @DisplayName("가입하면 201과 id·닉네임을 주고, 이메일은 소문자로, 비밀번호는 해시로 저장하고, 지갑도 함께 만든다")
    void signUp() throws Exception {
        int n = SEQ.incrementAndGet();
        String email = "Minsu" + n + "@Example.COM";
        String nickname = "가입" + n;

        signUp(" " + email + " ", "password1!", nickname)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.nickname").value(nickname));

        User user = userRepository.findByEmail(email).orElseThrow();
        assertThat(user.getEmail()).isEqualTo("minsu" + n + "@example.com");
        assertThat(user.passwordMatches("password1!", passwordEncoder)).isTrue();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT balance FROM wallets WHERE user_id = ?", Long.class, user.getId()))
                .as("가입 이벤트로 지갑이 잔액 0으로 생긴다")
                .isZero();
    }

    @Test
    @DisplayName("닉네임은 내부 표현이 다른 같은 한글(NFD)로 보내도 NFC로 저장한다")
    void storesNicknameAsNfc() throws Exception {
        int n = SEQ.incrementAndGet();
        String nickname = "하루" + n;

        signUp(uniqueEmail(), "password1!", Normalizer.normalize(nickname, Normalizer.Form.NFD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nickname").value(nickname));
    }

    @Test
    @DisplayName("이미 가입된 이메일이면 대소문자가 달라도 409 DUPLICATE_EMAIL")
    void rejectsDuplicateEmail() throws Exception {
        String email = uniqueEmail();
        signUp(email, "password1!", uniqueNickname()).andExpect(status().isCreated());

        signUp(email.toUpperCase(), "password1!", uniqueNickname())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"));
    }

    @Test
    @DisplayName("이미 쓰는 닉네임이면 대소문자가 달라도 409 DUPLICATE_NICKNAME")
    void rejectsDuplicateNickname() throws Exception {
        String nickname = "Haru" + SEQ.incrementAndGet();
        signUp(uniqueEmail(), "password1!", nickname).andExpect(status().isCreated());

        signUp(uniqueEmail(), "password1!", nickname.toLowerCase())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_NICKNAME"));
    }

    @Test
    @DisplayName("영어가 아닌 글자가 든 이메일은 400")
    void rejectsNonAsciiEmail() throws Exception {
        signUp("하루" + SEQ.incrementAndGet() + "@example.com", "password1!", uniqueNickname())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("email"));
    }

    @Test
    @DisplayName("비밀번호가 8자보다 짧으면 400")
    void rejectsShortPassword() throws Exception {
        signUp(uniqueEmail(), "short1!", uniqueNickname())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("password"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("비밀번호는 8~20자여야 합니다"));
    }

    @Test
    @DisplayName("비밀번호가 20자보다 길면 400")
    void rejectsLongPassword() throws Exception {
        signUp(uniqueEmail(), "a".repeat(20), uniqueNickname()).andExpect(status().isCreated());
        signUp(uniqueEmail(), "a".repeat(21), uniqueNickname())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("password"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("비밀번호는 8~20자여야 합니다"));
    }

    @Test
    @DisplayName("20자 안이어도 UTF-8로 72바이트가 넘는 비밀번호는 400 (BCrypt는 72바이트까지만 씀)")
    void rejectsPasswordOver72Bytes() throws Exception {
        String emoji18 = "😀".repeat(18); // 18자, 72바이트: 통과
        String emoji19 = "😀".repeat(19); // 19자, 76바이트: 거부

        signUp(uniqueEmail(), emoji18, uniqueNickname()).andExpect(status().isCreated());
        signUp(uniqueEmail(), emoji19, uniqueNickname())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("password"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("비밀번호가 너무 깁니다. 한글·이모지를 줄여 주세요"));
    }

    @Test
    @DisplayName("닉네임에 특수문자·공백이 있으면 400")
    void rejectsNicknameWithSymbols() throws Exception {
        signUp(uniqueEmail(), "password1!", "하루 섬!")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("nickname"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("닉네임은 한글, 영문, 숫자만 쓸 수 있습니다"));
    }

    @Test
    @DisplayName("닉네임이 2자보다 짧으면 400")
    void rejectsShortNickname() throws Exception {
        signUp(uniqueEmail(), "password1!", "하")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].message").value("닉네임은 2~12자여야 합니다"));
    }

    @Test
    @DisplayName("비어 있는 입력칸은 '입력해 주세요' 하나만 알려 준다 (길이·형식 문구가 같이 나오지 않음)")
    void reportsBlankFieldOnce() throws Exception {
        signUp("", "", "  ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.length()").value(3))
                .andExpect(
                        jsonPath("$.fieldErrors[?(@.field == 'email')].message").value("이메일을 입력해 주세요"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'password')].message")
                        .value("비밀번호를 입력해 주세요"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'nickname')].message")
                        .value("닉네임을 입력해 주세요"));
    }

    @Test
    @DisplayName("전각 공백(U+3000)만 넣은 입력칸도 빈 칸으로 보고 '입력해 주세요' 하나만 알려 준다")
    void treatsFullWidthSpaceAsBlank() throws Exception {
        String blank = "　".repeat(8);
        signUp(uniqueEmail(), blank, blank)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.length()").value(2))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'password')].message")
                        .value("비밀번호를 입력해 주세요"))
                .andExpect(jsonPath("$.fieldErrors[?(@.field == 'nickname')].message")
                        .value("닉네임을 입력해 주세요"));
        checkNickname(blank)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("닉네임을 입력해 주세요"));
    }

    @Test
    @DisplayName("한 IP에서 1분에 20번 넘게 가입을 부르면 429. 입력값이 틀린 요청도 센다")
    void limitsSignupPerIp() throws Exception {
        String ip = uniqueIp();
        for (int i = 0; i < 20; i++) {
            perform(
                            post("/api/auth/signup")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{}"),
                            ip)
                    .andExpect(status().isBadRequest());
        }

        perform(post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content("{}"), ip)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
        // 다른 IP는 막히지 않는다
        signUp(uniqueEmail(), "password1!", uniqueNickname()).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("동시 가입이 중복 확인을 지나쳐도 DB가 막고, 그때 알려 주는 제약 이름은 서비스가 409로 바꾸는 이름과 같다")
    void duplicateIsReportedWithConstraintName() {
        String email = uniqueEmail();
        String nickname = uniqueNickname();
        userRepository.saveAndFlush(User.signUpWithEmail(email, HASH, nickname));

        assertThat(constraintOf(() -> userRepository.saveAndFlush(User.signUpWithEmail(email, HASH, uniqueNickname()))))
                .isEqualTo("uk_users_email");
        assertThat(constraintOf(() -> userRepository.saveAndFlush(User.signUpWithEmail(uniqueEmail(), HASH, nickname))))
                .isEqualTo("uk_users_nickname");
    }

    // ---------------------------------------------------------------- 닉네임 중복 확인

    @Test
    @DisplayName("닉네임 중복 확인: 아무도 안 쓰면 true, 대소문자만 다른 닉네임이 있으면 false")
    void checkNickname() throws Exception {
        String nickname = "Island" + SEQ.incrementAndGet();
        checkNickname(nickname)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true));

        signUp(uniqueEmail(), "password1!", nickname).andExpect(status().isCreated());

        checkNickname(nickname.toUpperCase()).andExpect(jsonPath("$.available").value(false));
    }

    @Test
    @DisplayName("닉네임 중복 확인도 형식이 틀리면 400과 입력칸을 알려 준다")
    void checkNicknameRejectsInvalidFormat() throws Exception {
        checkNickname("하루!")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("nickname"));
    }

    @Test
    @DisplayName("금칙어가 든 닉네임은 대소문자가 달라도, 낱말 안에 끼어 있어도 400이고 가입하지 않는다")
    void rejectsNicknameWithBannedWord() throws Exception {
        TestBannedWords.with(jdbcTemplate, bannedWordFilter, "nogood", () -> {
            for (String nickname : new String[] {"NoGood" + SEQ.incrementAndGet(), "하루nOgOoD섬"}) {
                String email = uniqueEmail();
                signUp(email, "password1!", nickname)
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                        .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                        .andExpect(jsonPath("$.fieldErrors[0].field").value("nickname"))
                        .andExpect(jsonPath("$.fieldErrors[0].message").value("닉네임에 쓸 수 없는 말이 들어 있습니다"));
                assertThat(userRepository.findByEmail(email)).as(nickname).isEmpty();
            }
        });
    }

    @Test
    @DisplayName("금칙어를 지우면 그 말이 든 닉네임으로 다시 가입할 수 있다 (서버를 다시 띄우지 않아도)")
    void acceptsNicknameAfterBannedWordRemoved() throws Exception {
        String nickname = "착한나쁜말" + SEQ.incrementAndGet();
        TestBannedWords.with(
                jdbcTemplate,
                bannedWordFilter,
                "나쁜말",
                () -> signUp(uniqueEmail(), "password1!", nickname).andExpect(status().isBadRequest()));

        signUp(uniqueEmail(), "password1!", nickname).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("닉네임 중복 확인도 금칙어가 들어 있으면 가입과 같은 400과 문구를 준다 (입력하는 동안 미리 알림)")
    void checkNicknameRejectsBannedWord() throws Exception {
        TestBannedWords.with(
                jdbcTemplate,
                bannedWordFilter,
                "nogood",
                () -> checkNickname("NOGOOD하루")
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                        .andExpect(jsonPath("$.fieldErrors[0].field").value("nickname"))
                        .andExpect(jsonPath("$.fieldErrors[0].message").value("닉네임에 쓸 수 없는 말이 들어 있습니다")));
    }

    @Test
    @DisplayName("닉네임 중복 확인: 닉네임이 비어 있거나 없으면 400")
    void checkNicknameRejectsBlankOrMissing() throws Exception {
        checkNickname("")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("닉네임을 입력해 주세요"));
        perform(get("/api/auth/check-nickname"), uniqueIp())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("한 IP에서 1분에 20번 넘게 닉네임 확인을 부르면 429")
    void limitsCheckNicknamePerIp() throws Exception {
        String ip = uniqueIp();
        for (int i = 0; i < 20; i++) {
            perform(get("/api/auth/check-nickname").param("nickname", "하루" + i), ip)
                    .andExpect(status().isOk());
        }

        perform(get("/api/auth/check-nickname").param("nickname", "하루"), ip).andExpect(status().isTooManyRequests());
    }

    // ---------------------------------------------------------------- 도우미

    private ResultActions signUp(String email, String password, String nickname) throws Exception {
        String body = """
                {"email": "%s", "password": "%s", "nickname": "%s"}
                """.formatted(email, password, nickname);
        return perform(
                post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body), uniqueIp());
    }

    private ResultActions checkNickname(String nickname) throws Exception {
        return perform(get("/api/auth/check-nickname").param("nickname", nickname), uniqueIp());
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, String ip) throws Exception {
        return mockMvc.perform(request.with(r -> {
            r.setRemoteAddr(ip);
            return r;
        }));
    }

    private static String constraintOf(Runnable save) {
        Throwable thrown = catchThrowable(save::run);
        assertThat(thrown).isInstanceOf(DataIntegrityViolationException.class);
        return ((org.hibernate.exception.ConstraintViolationException) thrown.getCause()).getConstraintName();
    }

    private static String uniqueEmail() {
        return "signup" + SEQ.incrementAndGet() + "@example.com";
    }

    private static String uniqueNickname() {
        return "가입" + SEQ.incrementAndGet();
    }

    private static String uniqueIp() {
        int n = SEQ.incrementAndGet();
        return "10.1." + (n / 250) + "." + (n % 250 + 1);
    }
}
