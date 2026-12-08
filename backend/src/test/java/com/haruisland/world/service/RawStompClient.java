package com.haruisland.world.service;

import java.net.URI;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/**
 * 테스트용 STOMP 클라이언트. WebSocket에 STOMP 프레임 문자열을 직접 써서 보내고, 받은 프레임과 서버가 닫은 close 코드를 기록한다.
 *
 * <p>Spring의 STOMP 클라이언트는 끊길 때 close 코드를 알려 주지 않아서 직접 만든다.
 */
class RawStompClient extends TextWebSocketHandler {

    static final long TIMEOUT_SECONDS = 5;
    private static final String ALLOWED_ORIGIN = "http://localhost:5173";

    private final CompletableFuture<Void> connected = new CompletableFuture<>();
    private final CompletableFuture<CloseStatus> closed = new CompletableFuture<>();
    private final Map<String, BlockingQueue<Frame>> messagesByDestination = new ConcurrentHashMap<>();
    private final BlockingQueue<Frame> errors = new LinkedBlockingQueue<>();
    private volatile WebSocketSession session;
    private int subscriptionCount;

    /** 그 토큰으로 연결하고 CONNECTED를 받을 때까지 기다린다. */
    static RawStompClient connect(int port, String token) throws Exception {
        RawStompClient client = new RawStompClient();
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.setOrigin(ALLOWED_ORIGIN);
        new StandardWebSocketClient()
                .execute(client, headers, URI.create("ws://localhost:" + port + "/ws"))
                .get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        client.send("CONNECT\naccept-version:1.2\nhost:localhost\nheart-beat:0,0\nAuthorization:Bearer " + token
                + "\n\n\u0000");
        client.connected.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        return client;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        this.session = session;
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        Frame frame = Frame.parse(message.getPayload());
        switch (frame.command()) {
            case "CONNECTED" -> connected.complete(null);
            case "MESSAGE" -> queueOf(frame.headers().get("destination")).add(frame);
            case "ERROR" -> errors.add(frame);
            default -> {}
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        closed.complete(status);
    }

    void send(String frame) throws Exception {
        session.sendMessage(new TextMessage(frame));
    }

    void subscribe(String destination) throws Exception {
        send("SUBSCRIBE\nid:sub-" + subscriptionCount++ + "\ndestination:" + destination + "\n\n\u0000");
    }

    void sendJson(String destination, String json) throws Exception {
        send("SEND\ndestination:" + destination + "\ncontent-type:application/json\n\n" + json + "\u0000");
    }

    /** 그 주소로 온 다음 메시지의 본문. 시간 안에 오지 않으면 null. */
    String nextMessage(String destination, Duration timeout) throws InterruptedException {
        Frame frame = queueOf(destination).poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
        return frame == null ? null : frame.body();
    }

    String nextMessage(String destination) throws InterruptedException {
        return nextMessage(destination, Duration.ofSeconds(TIMEOUT_SECONDS));
    }

    /** 서버가 보낸 ERROR 프레임의 {@code message} 헤더. 시간 안에 오지 않으면 null. */
    String nextErrorMessage() throws InterruptedException {
        Frame frame = errors.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        return frame == null ? null : frame.headers().get("message");
    }

    /** 그 주소로 지금까지 받은 메시지를 버린다. */
    void clear(String destination) {
        queueOf(destination).clear();
    }

    CloseStatus closeStatus() throws Exception {
        return closed.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    boolean isOpen() {
        return !closed.isDone() && session.isOpen();
    }

    void closeQuietly() throws Exception {
        if (session != null && session.isOpen()) {
            session.close();
        }
    }

    private BlockingQueue<Frame> queueOf(String destination) {
        return messagesByDestination.computeIfAbsent(destination, key -> new LinkedBlockingQueue<>());
    }

    record Frame(String command, Map<String, String> headers, String body) {

        static Frame parse(String raw) {
            int headerEnd = raw.indexOf("\n\n");
            String head = headerEnd < 0 ? raw : raw.substring(0, headerEnd);
            String body = headerEnd < 0 ? "" : raw.substring(headerEnd + 2).replace("\u0000", "");
            String[] lines = head.split("\n");
            Map<String, String> headers = new HashMap<>();
            for (int i = 1; i < lines.length; i++) {
                int colon = lines[i].indexOf(':');
                if (colon > 0) {
                    headers.putIfAbsent(lines[i].substring(0, colon), lines[i].substring(colon + 1));
                }
            }
            return new Frame(lines[0].strip(), headers, body);
        }
    }
}
