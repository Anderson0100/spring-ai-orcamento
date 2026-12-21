package dio.budgeting;

import dio.budgeting.infrastructure.http.ApiAccessFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"budgeting.ai.enabled=false", "spring.ai.openai.base-url=http://127.0.0.1:9",
        "spring.datasource.url=jdbc:h2:mem:disabled-ai-test;DB_CLOSE_DELAY=-1"})
@ActiveProfiles("test")
class AiDisabledTest {
    @Autowired WebApplicationContext context;
    @Autowired ApiAccessFilter accessFilter;

    @Test
    void disabledAiReturns503BeforeAnyProviderCall() throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(accessFilter).build();
        mvc.perform(multipart("/transactions/ai")
                        .file(new MockMultipartFile("file", "fictional.mp3", "audio/mpeg", new byte[]{1, 2}))
                        .header("X-API-Token", "ci-offline-token-not-for-deployment-123456"))
                .andExpect(status().isServiceUnavailable());
    }
}
