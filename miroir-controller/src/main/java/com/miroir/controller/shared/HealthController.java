package com.miroir.controller.shared;

import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;

import org.springframework.web.bind.annotation.*;

@RestController
public class HealthController {

    @GetMapping("/api/health")
    public ResultMessage<Void> health() {
        return ResultUtil.of(true, "MIROIR backend is running", 200, null);
    }
}
