package com.docchat.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** What one visitor may use. The address header is only trustworthy if the hosting provider always sets it itself. */
@ConfigurationProperties("docchat.visitor")
public record VisitorSettings(int filesAtOnce, int questionsPerDay, int chunksPerDay, int questionsPerAddress,
        int uploadsPerAddress, int answersAtOnce, String addressHeader) {
}
