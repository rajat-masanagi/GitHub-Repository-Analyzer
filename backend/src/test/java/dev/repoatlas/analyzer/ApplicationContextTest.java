package dev.repoatlas.analyzer;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(properties = {
        "spring.ai.model.chat=none",
        "spring.ai.model.embedding.text=none",
        "spring.ai.google.genai.api-key=test-key",
        "spring.ai.google.genai.embedding.api-key=test-key",
        "spring.ai.vectorstore.pinecone.api-key=test-key",
        "spring.ai.vectorstore.pinecone.index-name=test-index"
})
class ApplicationContextTest {

    @MockitoBean
    ChatClient.Builder chatClientBuilder;

    @MockitoBean
    VectorStore vectorStore;

    @Test
    void applicationContextStartsWithWebInfrastructure() {
        // A full context smoke test catches missing framework beans and filter wiring issues.
    }
}
