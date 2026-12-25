package com.example.login.integration.x.dto;

import java.time.LocalDateTime;

public record XPost(
        String id,
        String text,
        LocalDateTime createdAt,
        XAuthor author,
        String url
) {
}
