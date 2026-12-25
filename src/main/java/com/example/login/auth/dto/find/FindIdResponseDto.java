package com.example.login.auth.dto.find;

import java.util.List;

public record FindIdResponseDto(
        List<String> emails
) {
}
