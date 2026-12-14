/**
 * Generic container for the outcome of an operation.
 *
 * Viva point (Generics, Lecture 24):
 *  - `T` is a type parameter, so the same class works for Student, Company, or
 *    anything else while keeping compile-time type safety.
 *  - This replaces a fragile pattern like returning a boolean and then asking
 *    the caller to rebuild the message outside.
 */
public class Result<T> {
    private final boolean success;
    private final String message;
    private final T value;

    private Result(boolean success, String message, T value) {
        this.success = success;
        this.message = message;
        this.value = value;
    }

    public static <T> Result<T> success(String message, T value) {
        return new Result<T>(true, message, value);
    }

    public static <T> Result<T> failure(String message, T value) {
        return new Result<T>(false, message, value);
    }

    public boolean isSuccess() {
        return success;
    }

    public String getMessage() {
        return message;
    }

    public T getValue() {
        return value;
    }
}
