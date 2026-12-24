package com.docchat.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** What all visitors together may use. Set below Google's own limits. */
@ConfigurationProperties("docchat.limits")
public record GeminiLimits(int chatCallsPerMinute, int chatCallsPerDay, int embeddingRequestsPerMinute,
        int embeddingTokensPerMinute, int uploadChunksPerDay, int searchesPerDay) {
}
