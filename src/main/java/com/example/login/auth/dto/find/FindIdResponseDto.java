package com.example.login.auth.dto.find;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

@Getter
@AllArgsConstructor
public class FindIdResponseDto {
    private List<String> emails;
    //private String nickname;
}