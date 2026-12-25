package com.example.login.follow.dto;

import java.util.List;

public record FollowPageResponseDto(
        List<FollowUserResponseDto> list,
        Long nextCursor
) {
}
