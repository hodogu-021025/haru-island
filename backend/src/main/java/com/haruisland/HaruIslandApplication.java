package com.haruisland;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class HaruIslandApplication {

    public static void main(String[] args) {
        SpringApplication.run(HaruIslandApplication.class, args);
    }
}
