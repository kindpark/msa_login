package com.example.login.profile.dto;

import com.example.login.user.entity.Users;
import lombok.Builder;

import java.time.LocalDateTime;

@Builder
public record ProfileResponseDto(
        Long id,
        String handle,
        String nickname,
        String bio,
        String profileImageUrl,
        String bannerImageUrl,
        LocalDateTime createdAt,
        Long followerCount,
        Long followingCount,
        Boolean me,
        Boolean followedByMe
) {
    // MSA로 나누면 PostCount를 이벤트로 받도록 한다.
    public static ProfileResponseDto from(
            Users user,
            Long viewerId,
            Long followerCount,
            Long followingCount,
            Boolean me,
            Boolean followedByMe){
        return ProfileResponseDto.builder()
                .id(user.getId())
                .handle(user.getHandle())
                .nickname(user.getNickname())
                .bio(user.getBio())
                .profileImageUrl(user.getProfileImageUrl())
                .bannerImageUrl(user.getBannerImageUrl())
                .createdAt(user.getCreatedAt())
                .followerCount(followerCount)
                .followingCount(followingCount)
                //잘 몰랐던 부분들. me와 followedByMe를 왜 이렇게 받아야 하는가?
                .me(me)
                .followedByMe(followedByMe)
                .build();
    }
}
