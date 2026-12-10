# 운영 이미지. 빌드는 backend 폴더에서 한다: docker build -t <이름> backend
# 이미지 안에는 비밀값을 넣지 않는다. 실행할 때 EC2의 .env에서 환경변수로 들어온다 (deploy/README.md).

# 1) 빌드: 테스트와 코드 모양 확인은 CI(backend-ci)가 이미 했으므로 실행 파일(bootJar)만 만든다.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
# 의존성만 먼저 받아 둔다. 소스만 바뀐 빌드는 이 층을 다시 쓴다.
RUN ./gradlew --no-daemon dependencies > /dev/null
COPY src src
RUN ./gradlew --no-daemon bootJar \
    && cp build/libs/*.jar app.jar \
    # 자주 바뀌는 우리 코드와 거의 안 바뀌는 라이브러리를 다른 층으로 나눈다. 배포 때 EC2가 바뀐 층만 받는다.
    && java -Djarmode=tools -jar app.jar extract --layers --destination extracted

# 2) 실행: JRE만 있는 이미지에 root가 아닌 사용자로 띄운다.
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 --no-create-home app
WORKDIR /app
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./
USER app
EXPOSE 8080
# 힙 크기 같은 JVM 옵션은 compose의 JAVA_TOOL_OPTIONS로 준다. 이미지를 다시 만들지 않고 바꿀 수 있다.
# HEALTHCHECK는 두지 않는다. 운영에서는 원본 비밀 헤더가 없는 요청이 403이라, 상태 확인은 헤더를 아는 배포 스크립트가 한다.
ENTRYPOINT ["java", "-jar", "app.jar"]
