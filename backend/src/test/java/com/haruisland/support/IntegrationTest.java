package com.haruisland.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * 앱 전체를 띄우는 통합 테스트에 붙인다.
 *
 * <p>test 프로필, 실제 PostgreSQL·Redis(Testcontainers), MockMvc, 테스트용 시계, 임의 포트의 실제 서버가 함께 준비된다. 서블릿
 * 컨테이너가 처리하는 오류(/error로 넘어가는 것)는 MockMvc로 재현되지 않아서 실제 서버로 확인한다. 이 애너테이션만 쓰면 모든 통합
 * 테스트가 같은 앱을 나눠 써서 컨테이너를 한 번만 띄운다.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
public @interface IntegrationTest {}
