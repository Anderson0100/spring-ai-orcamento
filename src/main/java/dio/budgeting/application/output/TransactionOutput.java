package dio.budgeting.application.output;

import dio.budgeting.domain.Transaction;

/** value mantém a mesma unidade da entrada e do banco: centavos inteiros. */
public record TransactionOutput(String id, String description, String category, long value) {
    public static TransactionOutput from(Transaction transaction) {
        return new TransactionOutput(
                transaction.getId().uuid().toString(),
                transaction.getDescription(),
                transaction.getCategory().name(),
                transaction.getAmount());
    }
}
