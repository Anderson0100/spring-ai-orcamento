package dio.budgeting.application;

import dio.budgeting.application.input.PersistTransactionInput;
import dio.budgeting.domain.Category;
import dio.budgeting.domain.InvalidTransactionException;
import dio.budgeting.domain.TransactionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.ai.support.ToolCallbacks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PersistTransactionUseCaseTest {
    private final TransactionRepository repository = mock(TransactionRepository.class);
    private final PersistTransactionUseCase useCase = new PersistTransactionUseCase(repository);

    @Test
    void invalidTransactionNeverReachesRepository() {
        assertThatThrownBy(() -> useCase.execute(new PersistTransactionInput("Mercado", 0, Category.GROCERIES)))
                .isInstanceOf(InvalidTransactionException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void keepsIntegerCentsWithoutLossOfPrecision() {
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        long amount = 9_007_199_254_740_993L;
        var result = useCase.execute(new PersistTransactionInput("Mercado", amount, Category.GROCERIES));
        assertThat(result.value()).isEqualTo(amount);
        verify(repository).save(any());
    }

    @Test
    void toolCallingCannotBypassDomainValidation() {
        var tool = ToolCallbacks.from(useCase)[0];
        assertThatThrownBy(() -> tool.call("""
                {"input":{"description":"Mercado","amount":-100,"category":"GROCERIES"}}
                """))
                .hasRootCauseInstanceOf(InvalidTransactionException.class);
        verifyNoInteractions(repository);
    }
}
