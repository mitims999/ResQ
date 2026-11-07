package com.example.resq.database;

import com.example.resq.ResqApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;

import static org.mockito.Mockito.mockStatic;

class DatabaseCheckRoutingTests {

    @Test
    void diagnosticModeReturnsWithoutStartingSpringOrReadingRealEnvironment() {
        String[] args = {"--check-db"};
        // The diagnostic entry point is mocked: no credential lookup or JDBC occurs.
        try (var diagnostic = mockStatic(DatabaseConnectionCheck.class);
             var spring = mockStatic(SpringApplication.class)) {
            ResqApplication.main(args);

            diagnostic.verify(() -> DatabaseConnectionCheck.main(args));
            spring.verifyNoInteractions();
        }
    }
}
