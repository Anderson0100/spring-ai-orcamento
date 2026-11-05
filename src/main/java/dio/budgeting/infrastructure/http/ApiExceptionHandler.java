package dio.budgeting.infrastructure.http;

import dio.budgeting.domain.InvalidTransactionException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(InvalidTransactionException.class)
    public ResponseEntity<ApiError> invalidTransaction(InvalidTransactionException exception) {
        return error(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> invalidJson() {
        return error(HttpStatus.BAD_REQUEST,
                "JSON inválido. Informe description, amount inteiro em centavos e category válida (GROCERIES, PHARMA ou AUTO).");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> invalidCategory() {
        return error(HttpStatus.BAD_REQUEST, "Categoria inválida. Use GROCERIES, PHARMA ou AUTO.");
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ApiError> missingAudio() {
        return error(HttpStatus.BAD_REQUEST, "Envie o arquivo de áudio no campo file.");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> oversizedAudio() {
        return error(HttpStatus.CONTENT_TOO_LARGE, "O arquivo de áudio deve ter no máximo 20 MB.");
    }

    private ResponseEntity<ApiError> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(new ApiError(message));
    }

    public record ApiError(String message) {}
}
