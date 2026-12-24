package com.docchat.ai;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientBuilderCustomizer;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.stereotype.Component;

import reactor.core.publisher.Flux;

/** Added to every ChatClient. It runs after the tool advisor, so it sees each call an agent makes. */
@Component
public class ChatCallCounter implements CallAdvisor, StreamAdvisor, ChatClientBuilderCustomizer {

    private final GeminiBudget budget;

    public ChatCallCounter(GeminiBudget budget) {
        this.budget = budget;
    }

    @Override
    public void customize(ChatClient.Builder builder) {
        builder.defaultAdvisors(this);
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        budget.takeChatCall();
        return chain.nextCall(request);
    }

    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
        return Flux.defer(() -> {
            budget.takeChatCall();
            return chain.nextStream(request);
        });
    }

    @Override
    public String getName() {
        return "chatCallCounter";
    }

    @Override
    public int getOrder() {
        return 0;
    }
}
