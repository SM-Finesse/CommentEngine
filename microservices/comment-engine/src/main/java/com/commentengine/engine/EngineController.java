package com.commentengine.engine;

import com.commentengine.api.LightRequest;
import com.commentengine.api.LightResponse;
import com.commentengine.api.SectionRequest;
import com.commentengine.api.SectionResponse;
import com.commentengine.api.Versions;
import jakarta.validation.Valid;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 엔진의 HTTP 입구 (설계서 5장 계약). 밖에 열지 않고 칩의 서비스가 compose 안에서 부른다 */
@RestController
public class EngineController {

    private final CommentService service;

    public EngineController(CommentService service) {
        this.service = service;
    }

    @PostMapping("/v1/comments/light")
    public LightResponse light(@Valid @RequestBody LightRequest request) {
        return service.light(request, Instant.now());
    }

    @PostMapping("/v1/comments/section")
    public SectionResponse section(@Valid @RequestBody SectionRequest request) {
        return service.section(request, Instant.now());
    }

    @GetMapping("/v1/info")
    public Versions info() {
        return service.info();
    }
}
