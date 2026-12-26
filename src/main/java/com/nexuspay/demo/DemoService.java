package com.nexuspay.demo;

import org.springframework.stereotype.Service;

@Service
public class DemoService {

    public String welcome() {
        return "Welcome to Nexus Pay";
    }

    public DemoInfo info() {
        return new DemoInfo("Nexus Pay", "0.0.1-SNAPSHOT", "UP");
    }
}
