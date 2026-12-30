package com.example.login.follow.controller;

import com.example.login.follow.service.FollowService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/internal")
public class InternalFollowController {
    private final FollowService followService;
    @GetMapping("/users/{id}/following-ids")
    public ResponseEntity<List<Long>> getFollowingIds(
            @PathVariable Long id){
        return ResponseEntity.ok(followService.getFollows(id));
    }
    @GetMapping("/users/{followerId}/following/{followingId}")
    public ResponseEntity<Boolean> isFollow(@PathVariable Long followerId, @PathVariable Long followingId){
        return ResponseEntity.ok(followService.isFollow(followerId, followingId));
    }
}
