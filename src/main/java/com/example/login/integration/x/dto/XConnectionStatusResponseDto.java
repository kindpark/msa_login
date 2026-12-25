package com.example.login.integration.x.dto;

public record XConnectionStatusResponseDto(
        boolean connected,
        String username,
        // official 에서 연결을 시작할 때만 값이 있다. 있으면 프론트가 그 주소(X 로그인)로 이동한다
        String authorizeUrl
) {
    public XConnectionStatusResponseDto(boolean connected, String username) {
        this(connected, username, null);
    }
}
