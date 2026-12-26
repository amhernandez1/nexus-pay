package com.nexuspay.demo;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/demo")
public class DemoController {

    private final DemoService demoService;

    public DemoController(DemoService demoService) {
        this.demoService = demoService;
    }

    @GetMapping
    public String welcome() {
        return demoService.welcome();
    }

    @GetMapping("/info")
    public DemoInfo info() {
        return demoService.info();
    }
}
