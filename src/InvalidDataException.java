/**
 * Checked exception for invalid domain data (bad CGPA, empty name, unknown company).
 *
 * Why checked and not IllegalArgumentException?
 *  A checked exception forces every caller to handle it, so no code path can
 *  silently accept bad data. serialVersionUID is set because exceptions are
 *  Serializable and a stable id avoids warnings.
 */
public class InvalidDataException extends Exception {
    private static final long serialVersionUID = 1L;

    public InvalidDataException(String message) {
        super(message);
    }
}
