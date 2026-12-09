package com.paysplit.api;

import com.paysplit.api.payments.FlutterwaveProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(FlutterwaveProperties.class)
public class PaySplitApiApplication {
    public static void main(String[] args) {
        SpringApplication.run(PaySplitApiApplication.class, args);
    }
}
