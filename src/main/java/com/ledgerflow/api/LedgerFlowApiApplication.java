package com.ledgerflow.api;

import com.ledgerflow.api.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.web.config.EnableSpringDataWebSupport;

import static org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode.VIA_DTO;

@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)
public class LedgerFlowApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(LedgerFlowApiApplication.class, args);
    }
}
