package com.damianp.hookstream.messaging;

import com.damianp.hookstream.config.HookstreamProperties;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicsConfig {

    @Bean
    public NewTopic deliveriesTopic(HookstreamProperties properties) {
        return TopicBuilder.name(properties.topics().deliveries())
                .partitions(properties.topics().partitions())
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic deadLetterTopic(HookstreamProperties properties) {
        return TopicBuilder.name(properties.topics().deadLetter())
                .partitions(1)
                .replicas(1)
                .build();
    }
}
