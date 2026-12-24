package com.example.login.user.controller;

import com.example.login.user.service.UsersService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 다른 서비스에서 이 사람이 있는 사람인지 확인을 한다.
 */
@RestController
@RequestMapping("/internal")
@RequiredArgsConstructor
public class InternalUserController {
    private final UsersService userService;
    @GetMapping("/users/{id}/exists")
    public ResponseEntity<Boolean> existsById(
            @PathVariable Long id){
        return ResponseEntity.ok(userService.existsById(id));
    }
}
