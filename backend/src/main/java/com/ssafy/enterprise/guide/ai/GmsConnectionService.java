package com.ssafy.enterprise.guide.ai;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("gms")
public class GmsConnectionService {

    private final ChatClient chatClient;

    public GmsConnectionService(ChatClient.Builder builder) {
        this.chatClient = builder.build();
    }

    public String checkConnection() {
        String answer = chatClient.prompt()
                .user("Reply with exactly GMS_OK and no other text.")
                .call()
                .content();

        if (answer == null || answer.isBlank()) {
            throw new IllegalStateException("GMS returned an empty response.");
        }
        return answer.strip();
    }
}
