package com.autoscalerx.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.cloudwatch.CloudWatchClient;
import software.amazon.awssdk.services.ecs.EcsClient;

import java.net.URI;

@Configuration
public class AwsClientConfig {

    @Bean
    public EcsClient ecsClient(
            @Value("${autoscalerx.aws.region:us-east-1}") String region,
            @Value("${autoscalerx.aws.endpoint:}") String endpoint,
            @Value("${autoscalerx.aws.access-key:test}") String accessKey,
            @Value("${autoscalerx.aws.secret-key:test}") String secretKey) {

        var builder = EcsClient.builder()
                .region(Region.of(region))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(accessKey, secretKey)));

        if (endpoint != null && !endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint));
        }
        return builder.build();
    }

    @Bean
    public CloudWatchClient cloudWatchClient(
            @Value("${autoscalerx.aws.region:us-east-1}") String region,
            @Value("${autoscalerx.aws.endpoint:}") String endpoint,
            @Value("${autoscalerx.aws.access-key:test}") String accessKey,
            @Value("${autoscalerx.aws.secret-key:test}") String secretKey) {

        var builder = CloudWatchClient.builder()
                .region(Region.of(region))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(accessKey, secretKey)));

        if (endpoint != null && !endpoint.isBlank()) {
            builder.endpointOverride(URI.create(endpoint));
        }
        return builder.build();
    }
}
