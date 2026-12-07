package com.example.smartSearch;

import java.net.URI;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

@Configuration
public class S3StorageConfiguration {
    @Bean
    @ConditionalOnProperty(name = "smartsearch.upload.storage", havingValue = "s3")
    S3Client s3Client(
            @Value("${smartsearch.upload.s3.endpoint}") String endpoint,
            @Value("${smartsearch.upload.s3.region}") String region,
            @Value("${smartsearch.upload.s3.access-key}") String accessKey,
            @Value("${smartsearch.upload.s3.secret-key}") String secretKey) {
        if (accessKey.isBlank() || secretKey.isBlank()) {
            throw new IllegalStateException(
                    "Set AWS_ACCESS_KEY_ID and AWS_SECRET_ACCESS_KEY to enable S3 image storage.");
        }

        return S3Client.builder()
                .endpointOverride(URI.create(endpoint))
                .region(Region.of(region))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(accessKey, secretKey)))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build();
    }
}
