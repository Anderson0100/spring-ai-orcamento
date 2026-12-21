package dio.budgeting;

import dio.budgeting.application.PersistTransactionUseCase;
import dio.budgeting.application.input.PersistTransactionInput;
import dio.budgeting.domain.Category;
import dio.budgeting.infrastructure.persistence.repository.TransactionEntityRepository;
import dio.budgeting.support.OpenAiStub;
import dio.budgeting.infrastructure.http.ApiAccessFilter;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
class TransactionApiTest {
    private static final OpenAiStub PROVIDER = new OpenAiStub();

    @DynamicPropertySource
    static void localProvider(DynamicPropertyRegistry registry) {
        registry.add("spring.ai.openai.base-url", PROVIDER::baseUrl);
        registry.add("spring.ai.openai.api-key", () -> "chave-ficticia-usada-apenas-no-servidor-local");
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:api-test;DB_CLOSE_DELAY=-1");
    }

    @Autowired WebApplicationContext context;
    @Autowired TransactionEntityRepository repository;
    @Autowired PersistTransactionUseCase persist;
    @Autowired ApiAccessFilter accessFilter;
    private static final String TEST_TOKEN = "ci-offline-token-not-for-deployment-123456";
    private MockMvc mvc;
    private MockMvc anonymousMvc;

    @BeforeEach
    void prepare() {
        repository.deleteAll();
        PROVIDER.reset();
        anonymousMvc = MockMvcBuilders.webAppContextSetup(context).addFilters(accessFilter).build();
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(accessFilter)
                .defaultRequest(get("/").header("X-API-Token", TEST_TOKEN)).build();
    }

    @AfterEach
    void noProviderErrors() {
        assertThat(PROVIDER.failure()).isNull();
    }

    @AfterAll
    static void stopProvider() { PROVIDER.close(); }

    @Test
    void anonymousReadIsRejected() throws Exception {
        anonymousMvc.perform(get("/transactions/GROCERIES")).andExpect(status().isUnauthorized());
        assertThat(PROVIDER.chatRequests()).isEmpty();
    }

    @Test
    void anonymousWriteIsRejectedBeforePersistence() throws Exception {
        anonymousMvc.perform(post("/transactions").contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":\"Mercado\",\"amount\":4990,\"category\":\"GROCERIES\"}"))
                .andExpect(status().isUnauthorized());
        assertThat(repository.count()).isZero();
    }

    @Test
    void invalidTokenIsRejectedBeforeAudioProvider() throws Exception {
        anonymousMvc.perform(multipart("/transactions/ai")
                .file(new MockMultipartFile("file", "fictional.mp3", "audio/mpeg", new byte[]{1, 2}))
                .header("X-API-Token", "invalid"))
                .andExpect(status().isUnauthorized());
        assertThat(PROVIDER.transcriptionCalls()).isZero();
    }

    @Test
    void incorrectAudioContentTypeDoesNotCallProvider() throws Exception {
        mvc.perform(multipart("/transactions/ai")
                .file(new MockMultipartFile("file", "demo.txt", "text/plain", new byte[]{1, 2})))
                .andExpect(status().isBadRequest());
        assertThat(PROVIDER.transcriptionCalls()).isZero();
    }

    @Test
    void createsAndReadsTransactionInIntegerCents() throws Exception {
        mvc.perform(post("/transactions").contentType(MediaType.APPLICATION_JSON).content("""
                {"description":"  Mercado  ","amount":4990,"category":"GROCERIES"}
                """))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.amount").value(4990))
                .andExpect(jsonPath("$.description").value("Mercado"))
                .andExpect(jsonPath("$.id").isNotEmpty());
        mvc.perform(get("/transactions/GROCERIES"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].amount").value(4990));
        mvc.perform(get("/transactions/AUTO"))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        assertThat(repository.count()).isEqualTo(1);
        assertThat(PROVIDER.chatRequests()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"description\":\" \",\"amount\":100,\"category\":\"GROCERIES\"}",
            "{\"description\":\"Mercado\",\"amount\":0,\"category\":\"GROCERIES\"}",
            "{\"description\":\"Mercado\",\"amount\":-1,\"category\":\"GROCERIES\"}",
            "{\"description\":\"Mercado\",\"amount\":49.9,\"category\":\"GROCERIES\"}",
            "{\"description\":\"Mercado\",\"amount\":100,\"category\":\"OUTRA\"}",
            "{\"description\":\"Mercado\",\"amount\":100}",
            "{\"description\":\"Mercado\",\"category\":\"GROCERIES\"}",
            "{}",
            "{"
    })
    void invalidJsonOrTransactionReturns400AndDoesNotSave(String body) throws Exception {
        mvc.perform(post("/transactions").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isNotEmpty());
        assertThat(repository.count()).isZero();
    }

    @Test
    void rejectsInvalidCategoryInQuery() throws Exception {
        mvc.perform(get("/transactions/OUTRA"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void rejectsEmptyAudioBeforeCallingProvider() throws Exception {
        mvc.perform(multipart("/transactions/ai")
                        .file(new MockMultipartFile("file", "vazio.mp3", "audio/mpeg", new byte[0])))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isNotEmpty());
        assertThat(PROVIDER.transcriptionCalls()).isZero();
        assertThat(repository.count()).isZero();
    }

    @Test
    void rejectsMissingAudio() throws Exception {
        mvc.perform(multipart("/transactions/ai"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void audioFlowExecutesRealToolPersistsAndReturnsSimulatedSpeech() throws Exception {
        sendAudio().andExpect(status().isOk())
                .andExpect(content().contentType("audio/mpeg"))
                .andExpect(content().bytes(OpenAiStub.AUDIO));

        var saved = repository.findAllByCategory(Category.GROCERIES);
        assertThat(saved).hasSize(1);
        assertThat(saved.getFirst().getAmount()).isEqualTo(4990);
        assertThat(saved.getFirst().getDescription()).isEqualTo("Mercado");
        assertThat(PROVIDER.transcriptionCalls()).isEqualTo(1);
        assertThat(PROVIDER.speechCalls()).isEqualTo(1);
        assertThat(PROVIDER.chatRequests()).hasSize(2);
        assertThat(PROVIDER.chatRequests().getFirst().path("tools").toString())
                .contains("persist-transaction", "list-transactions-by-category");
        assertThat(PROVIDER.chatRequests().getLast().path("messages").toString())
                .contains("\"role\":\"tool\"", saved.getFirst().getId().toString(), "4990");
    }

    @Test
    void audioQueryUsesSavedDataWithoutCreatingAnotherTransaction() throws Exception {
        persist.execute(new PersistTransactionInput("Farmácia", 2500, Category.PHARMA));
        PROVIDER.scenario("list-transactions-by-category", Map.of("category", "PHARMA"),
                "Você tem um gasto de 25 reais na farmácia.");

        sendAudio().andExpect(status().isOk()).andExpect(content().bytes(OpenAiStub.AUDIO));

        assertThat(repository.count()).isEqualTo(1);
        assertThat(PROVIDER.chatRequests()).hasSize(2);
        assertThat(PROVIDER.chatRequests().getLast().path("messages").toString())
                .contains("Farmácia", "2500");
    }

    @Test
    void invalidTransactionRequestedByModelDoesNotReachDatabase() throws Exception {
        PROVIDER.scenario("persist-transaction", Map.of("input", Map.of(
                "description", "Mercado", "amount", 0, "category", "GROCERIES")),
                "Informe um valor maior que zero para registrar o gasto.");

        // Spring AI devolve a falha da ferramenta ao modelo, que pode pedir a correção em voz.
        sendAudio().andExpect(status().isOk()).andExpect(content().bytes(OpenAiStub.AUDIO));
        assertThat(repository.count()).isZero();
        assertThat(PROVIDER.speechCalls()).isEqualTo(1);
        assertThat(PROVIDER.chatRequests()).hasSize(2);
        assertThat(PROVIDER.chatRequests().getLast().path("messages").toString())
                .contains("\"role\":\"tool\"", "maior que zero");
    }

    private org.springframework.test.web.servlet.ResultActions sendAudio() throws Exception {
        // O provedor simulado não precisa de áudio real nem de gravações pessoais.
        return mvc.perform(multipart("/transactions/ai")
                .file(new MockMultipartFile("file", "comando.m4a", "audio/mp4", new byte[]{1, 2, 3})));
    }
}
