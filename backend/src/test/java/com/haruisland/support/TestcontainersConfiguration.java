package com.haruisland.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * 통합 테스트가 쓰는 실제 PostgreSQL·Redis와 테스트용 시계.
 *
 * <p>이미지 버전은 로컬 docker-compose.yml과 같게 맞춘다. 부분 unique 인덱스, FOR UPDATE 잠금, Redis Lua 스크립트는 H2나 가짜 객체로는
 * 확인할 수 없어서 실제 DB를 띄운다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"));
    }

    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> redisContainer() {
        return new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine")).withExposedPorts(6379);
    }

    /** 앱의 Clock 빈 대신 주입되는 테스트용 시계. 테스트는 MutableClock을 주입받아 시각을 고정한다. */
    @Bean
    @Primary
    MutableClock testClock() {
        return new MutableClock();
    }
}
