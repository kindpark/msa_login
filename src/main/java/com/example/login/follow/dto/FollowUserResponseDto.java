package com.example.login.follow.dto;

import com.example.login.user.entity.Users;
import lombok.Builder;

@Builder
public record FollowUserResponseDto(
        Long id,
        String handle,
        String nickname,
        String bio,
        String profileImageUrl,
        Boolean followedByMe
) {
    public static FollowUserResponseDto from(Users user, Boolean followedByMe){
        return FollowUserResponseDto.builder()
                .id(user.getId())
                .handle(user.getHandle())
                .nickname(user.getNickname())
                .bio(user.getBio())
                .profileImageUrl(user.getProfileImageUrl())
                .followedByMe(followedByMe)
                .build();
    }
}
