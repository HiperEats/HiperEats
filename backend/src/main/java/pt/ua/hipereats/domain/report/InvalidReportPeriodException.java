package pt.ua.hipereats.domain.report;

/** A report period that ends before it starts, or has a day outside the years 1 to 9999 (HE-484). */
public class InvalidReportPeriodException extends RuntimeException {

    public InvalidReportPeriodException(String message) {
        super(message);
    }
}
