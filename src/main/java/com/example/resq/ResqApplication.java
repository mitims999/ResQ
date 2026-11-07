package com.example.resq;

import java.util.Arrays;

import com.example.resq.database.DatabaseConnectionCheck;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class ResqApplication {

    public static void main(String[] args) {
        if (Arrays.asList(args).contains("--check-db")) {
            // Diagnostic mode must return before any Spring/Flyway initialization.
            DatabaseConnectionCheck.main(args);
            return;
        }
        SpringApplication.run(ResqApplication.class, args);
    }
}
