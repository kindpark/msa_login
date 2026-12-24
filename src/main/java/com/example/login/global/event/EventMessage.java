package com.example.login.global.event;

import com.example.login.global.common.BusinessException;
import com.example.login.global.common.ErrorCode;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Getter
@NoArgsConstructor      // ← 이게 핵심: Jackson 이 빈 객체를 먼저 만든다
@JsonIgnoreProperties(ignoreUnknown = true)
public class EventMessage {

    private static final String TYPE_FOLLOW_CREATED = "follow.created";
    private static final String TYPE_POSTLIKE_CREATED = "like.created";
    private static final String TYPE_USER_TOKEN_REVOKE = "user.token.revoked";
    private static final String TYPE_USER_DELETED = "user.deleted";
    private static final String TYPE_USER_SIGN_UP = "user.created";
    private String eventId;
    private String type;
    private Instant occurredAt;
    private Long actorId;
    private Long recipientId;
    private Long postId;
    private Long parentId;

    public EventMessage(
            String eventId,
            String type,
            Instant occurredAt,
            Long actorId,
            Long recipientId,
            Long postId,
            Long parentId
    ){
        this.eventId = eventId;
        this.type = type;
        this.occurredAt = occurredAt;
        this.actorId = actorId;
        this.recipientId = recipientId;
        this.postId = postId;
        this.parentId = parentId;
    }
    public static EventMessage ofFollow(Long userId, Long targetUserId) {
        if(userId.equals(targetUserId)){
            throw new BusinessException(ErrorCode.SELF_FOLLOW);
        }
        return new EventMessage(
                UUID.randomUUID().toString(), // 새 UUID를 문자열로 변환
                TYPE_FOLLOW_CREATED,          // "follow.created"
                Instant.now(),                // 현재 UTC 시각 (ISO-8601 직렬화용)
                userId,                       // actorId (팔로우를 건 사람)
                targetUserId,                 // recipientId (팔로우를 받은 사람)
                null,                         // postId
                null                          // parentId
        );
    }

    public static EventMessage ofPostLike(
            Long likerId,
            Long postId,
            Long postAuthorId) {
        return new EventMessage(
                UUID.randomUUID().toString(),
                TYPE_POSTLIKE_CREATED,
                Instant.now(),
                likerId,
                postAuthorId,
                postId,
                null
        );
    }
    public static EventMessage ofUserDeleted(
            Long userId
    ){

        return new EventMessage(
                UUID.randomUUID().toString(),
                TYPE_USER_DELETED,
                Instant.now(),
                userId,
                null,
                null,
                null
        );
    }
    public static EventMessage ofRevoke(
            Long userId
    ){
        return new EventMessage(
                UUID.randomUUID().toString(),
                TYPE_USER_TOKEN_REVOKE,
                Instant.now(),
                userId,
                null,
                null,
                null
        );
    }

    public static EventMessage ofUserSignup(
            Long userId
    ) {
        return new EventMessage(
                UUID.randomUUID().toString(),
                TYPE_USER_SIGN_UP,
                Instant.now(),
                null,
                userId,
                null,
                null
        );
    }
}
