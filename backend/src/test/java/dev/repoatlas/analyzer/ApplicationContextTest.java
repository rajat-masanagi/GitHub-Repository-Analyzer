package dev.repoatlas.analyzer;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.ai.model.chat=none",
        "spring.ai.model.embedding=none",
        "spring.ai.vectorstore.pinecone.api-key=test-key",
        "spring.ai.vectorstore.pinecone.index-name=test-index"
})
class ApplicationContextTest {

    @Autowired
    @Qualifier("repositoryDownloadExecutor")
    private java.util.concurrent.Executor repositoryDownloadExecutor;

    @Autowired
    @Qualifier("localAiExecutor")
    private java.util.concurrent.Executor localAiExecutor;

    @MockitoBean
    ChatClient.Builder chatClientBuilder;

    @MockitoBean
    VectorStore vectorStore;

    @Test
    void applicationContextStartsWithWebInfrastructure() {
        assertThat(repositoryDownloadExecutor).isInstanceOf(ThreadPoolTaskExecutor.class);
        assertThat(localAiExecutor).isInstanceOf(ThreadPoolTaskExecutor.class);
        assertThat(((ThreadPoolTaskExecutor) repositoryDownloadExecutor).getCorePoolSize()).isEqualTo(6);
        assertThat(((ThreadPoolTaskExecutor) localAiExecutor).getCorePoolSize()).isEqualTo(2);
    }
}
