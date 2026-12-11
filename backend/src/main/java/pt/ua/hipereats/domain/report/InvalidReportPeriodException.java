package pt.ua.hipereats.domain.report;

/** A report period that ends before it starts (HE-484). */
public class InvalidReportPeriodException extends RuntimeException {

    public InvalidReportPeriodException(String message) {
        super(message);
    }
}
