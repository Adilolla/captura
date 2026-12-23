package com.captura;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class CapturaApplication {
    public static void main(String[] args) { SpringApplication.run(CapturaApplication.class, args); }
}
