package dio.budgeting.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TransactionTest {
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t\n"})
    void rejectsMissingDescription(String description) {
        assertThatThrownBy(() -> new Transaction(description, 100, Category.GROCERIES))
                .isInstanceOf(InvalidTransactionException.class).hasMessageContaining("descrição");
    }

    @Test
    void rejectsDescriptionAboveDatabaseLimit() {
        assertThatThrownBy(() -> new Transaction("a".repeat(256), 100, Category.GROCERIES))
                .isInstanceOf(InvalidTransactionException.class).hasMessageContaining("255");
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, Long.MIN_VALUE})
    void rejectsNonPositiveAmount(long amount) {
        assertThatThrownBy(() -> new Transaction("Mercado", amount, Category.GROCERIES))
                .isInstanceOf(InvalidTransactionException.class).hasMessageContaining("maior que zero");
    }

    @Test
    void rejectsMissingCategory() {
        assertThatThrownBy(() -> new Transaction("Mercado", 100, null))
                .isInstanceOf(InvalidTransactionException.class).hasMessageContaining("categoria");
    }

    @Test
    void acceptsOneCentAndNormalizesDescription() {
        var transaction = new Transaction("  Mercado  ", 1, Category.GROCERIES);
        assertThat(transaction.getDescription()).isEqualTo("Mercado");
        assertThat(transaction.getAmount()).isEqualTo(1);
        assertThat(transaction.getId().uuid()).isNotNull();
    }

    @Test
    void acceptsDescriptionAtLimitAfterTrimming() {
        var transaction = new Transaction(" " + "a".repeat(255) + " ", 100, Category.AUTO);
        assertThat(transaction.getDescription()).hasSize(255);
    }

    @Test
    void constructorUsedByPersistenceAlsoValidates() {
        assertThatThrownBy(() -> new Transaction(new TransactionId(), "Mercado", 0, Category.GROCERIES))
                .isInstanceOf(InvalidTransactionException.class);
    }
}
