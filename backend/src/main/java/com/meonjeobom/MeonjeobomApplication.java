package com.meonjeobom;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class MeonjeobomApplication {
    public static void main(String[] args) {
        SpringApplication.run(MeonjeobomApplication.class, args);
    }
}
