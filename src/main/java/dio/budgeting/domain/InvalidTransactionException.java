package dio.budgeting.domain;

/** Indica que uma transação não respeita as regras do domínio. */
public class InvalidTransactionException extends IllegalArgumentException {
    public InvalidTransactionException(String message) {
        super(message);
    }
}
