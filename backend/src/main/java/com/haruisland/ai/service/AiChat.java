package com.haruisland.ai.service;

import com.haruisland.ai.config.AiProperties;
import com.haruisland.ai.domain.AiCallResult;
import com.haruisland.ai.domain.AiFailure;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;

/**
 * LLM에 요청 한 번을 보낸다. AI 호출은 Spring AI {@link ChatClient}로만 한다 (모델을 바꿀 때 코드는 그대로 두고 설정만 바꿈).
 *
 * <p>사용자 문장은 템플릿을 거치지 않는 메시지로 그대로 보낸다. 문장에 중괄호가 있어도 깨지지 않고, 지시문과 섞이지 않는다. 도구(툴)는 주지
 * 않는다: 일정 조회처럼 서버가 대신 실행할 일이 있으면 요청 사이에 서버가 직접 하고, LLM에게는 그 결과만 보여 준다.
 */
@Component
public class AiChat {

    /** 제공자 예외 메시지 앞의 HTTP 상태 (예: "503 Service Unavailable. ..."). */
    private static final Pattern LEADING_STATUS = Pattern.compile("^\\s*([1-5]\\d\\d)\\b");

    private final ChatClient chatClient;
    private final AiProperties properties;

    /**
     * 제한 시간을 걸기 위해 LLM 호출을 따로 실행한다. 요청마다 가벼운 가상 스레드 하나를 쓴다.
     *
     * <p>제한 시간은 사용자를 기다리게 하지 않는 데까지만이다. {@link CompletableFuture#cancel}은 실행 중인 스레드를 중단하지 않아서,
     * 503을 준 뒤에도 이 가상 스레드는 Gemini 응답이나 HTTP 클라이언트의 자체 제한 시간까지 기다린다. 사용자별 호출 제한(1분 5회)이 있어
     * 쌓여도 몇 개뿐이다.
     */
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public AiChat(ChatClient.Builder chatClientBuilder, AiProperties properties) {
        this.chatClient = chatClientBuilder.build();
        this.properties = properties;
    }

    /**
     * 지시문과 사용자 메시지로 LLM에 한 번 묻고 답 글자를 받는다.
     *
     * @throws AiCallException 제한 시간 초과(TIMEOUT), 제공자 오류(PROVIDER_ERROR)
     */
    public String call(String systemPrompt, String userMessage) {
        CompletableFuture<String> future = CompletableFuture.supplyAsync(
                () -> chatClient
                        .prompt()
                        .messages(new SystemMessage(systemPrompt), new UserMessage(userMessage))
                        .call()
                        .content(),
                executor);
        try {
            return future.get(properties.timeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            // 결과를 버린다는 표시일 뿐, 진행 중인 Gemini 호출을 끊지는 않는다 (위 executor 설명).
            future.cancel(true);
            throw new AiCallException(
                    AiCallResult.TIMEOUT,
                    AiFailure.of("TimeoutException", properties.timeout().toSeconds() + "초 안에 답이 오지 않음"),
                    e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            future.cancel(true);
            throw new AiCallException(AiCallResult.PROVIDER_ERROR, AiFailure.of("InterruptedException", "대기 중 중단됨"), e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            throw new AiCallException(AiCallResult.PROVIDER_ERROR, providerFailure(cause), cause);
        }
    }

    /** 제공자 오류에서 HTTP 상태(알 수 있으면), 예외 종류, 짧은 메시지를 꺼낸다. 예외 사슬을 따라가며 상태가 적힌 메시지를 찾는다. */
    static AiFailure providerFailure(Throwable error) {
        Integer status = null;
        Throwable root = error;
        for (Throwable current = error; current != null; current = current.getCause()) {
            root = current;
            if (status == null && current.getMessage() != null) {
                Matcher matcher = LEADING_STATUS.matcher(current.getMessage());
                if (matcher.find()) {
                    status = Integer.valueOf(matcher.group(1));
                }
            }
            if (current.getCause() == current) {
                break;
            }
        }
        return new AiFailure(status, root.getClass().getSimpleName(), root.getMessage());
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
