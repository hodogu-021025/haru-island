package com.haruisland.common.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

/**
 * API 문서 화면(Swagger UI, local 프로필에서만 켜짐)에 Access Token을 넣는 [Authorize] 버튼을 만든다.
 *
 * <p>로그인 API로 받은 {@code accessToken}을 넣으면 모든 요청에 {@code Authorization: Bearer}가 붙어서, 로그인이 필요한 API를 문서
 * 화면에서 바로 불러 볼 수 있다.
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(title = "haru-island API"),
        security = @SecurityRequirement(name = OpenApiConfig.BEARER))
@SecurityScheme(name = OpenApiConfig.BEARER, type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
class OpenApiConfig {

    static final String BEARER = "bearerAuth";
}
