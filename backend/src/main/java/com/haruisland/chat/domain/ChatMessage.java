package com.haruisland.chat.domain;

import com.haruisland.auth.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "chat_messages")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChatMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "island_id", nullable = false, updatable = false)
    private Long islandId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sender_id", nullable = false, updatable = false)
    private User sender;

    @Column(nullable = false, length = 200)
    private String content;

    @Column(nullable = false)
    private boolean blinded;

    @Column(name = "sent_at", nullable = false, updatable = false)
    private Instant sentAt;

    public ChatMessage(Long islandId, User sender, String content, Instant sentAt) {
        this.islandId = islandId;
        this.sender = sender;
        this.content = content;
        this.sentAt = sentAt;
    }

    public boolean isWrittenBy(Long userId) {
        return sender.getId().equals(userId);
    }

    public void blind() {
        this.blinded = true;
    }
}
