package dio.budgeting.domain;

import lombok.Getter;

import java.util.Objects;

@Getter
public class Transaction {
    private final TransactionId id;
    private final String description;
    private final long amount;
    private final Category category;

    public Transaction(String description, long amount, Category category) {
        this(new TransactionId(), description, amount, category);
    }

    // Os dois construtores passam pelas mesmas regras, inclusive na leitura do banco.
    public Transaction(TransactionId id, String description, long amount, Category category) {
        if (description == null || description.isBlank()) {
            throw new InvalidTransactionException("A descrição é obrigatória.");
        }
        String normalizedDescription = description.strip();
        if (normalizedDescription.length() > 255) {
            throw new InvalidTransactionException("A descrição deve ter no máximo 255 caracteres.");
        }
        if (amount <= 0) {
            throw new InvalidTransactionException("O valor deve ser maior que zero, em centavos.");
        }
        if (category == null) {
            throw new InvalidTransactionException("A categoria é obrigatória.");
        }
        this.id = Objects.requireNonNull(id, "O identificador é obrigatório.");
        this.description = normalizedDescription;
        this.amount = amount;
        this.category = category;
    }
}
