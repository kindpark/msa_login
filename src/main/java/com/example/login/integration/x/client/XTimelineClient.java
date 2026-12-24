package com.example.login.integration.x.client;

import com.example.login.integration.x.dto.XTimelineResponseDto;

public interface XTimelineClient {
    XTimelineResponseDto fetchTimeline(Long userId, String cursor, int size);
}
