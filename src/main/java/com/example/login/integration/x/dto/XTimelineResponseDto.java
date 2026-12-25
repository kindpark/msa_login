package com.example.login.integration.x.dto;

import java.util.List;

public record XTimelineResponseDto(
        List<XPost> items,
        String nextCursor
) {
}
