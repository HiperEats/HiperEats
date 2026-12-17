package pt.ua.hipereats.adapters.in.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import pt.ua.hipereats.application.AccountDeactivatedException;
import pt.ua.hipereats.application.AccountNotFoundException;
import pt.ua.hipereats.application.BookingOfAnotherCourierException;
import pt.ua.hipereats.application.CannotDeactivateLastAdminException;
import pt.ua.hipereats.application.CannotDeactivateOwnAccountException;
import pt.ua.hipereats.application.DeliveryNotAllowedException;
import pt.ua.hipereats.application.DeliveryRequiredException;
import pt.ua.hipereats.application.EmailAlreadyUsedException;
import pt.ua.hipereats.application.IdentityProviderUnavailableException;
import pt.ua.hipereats.application.InvalidCredentialsException;
import pt.ua.hipereats.application.InvalidRulesOfUseException;
import pt.ua.hipereats.application.NoActiveUseException;
import pt.ua.hipereats.application.NotAnActiveTechnicianException;
import pt.ua.hipereats.application.OrderAlreadyTakenException;
import pt.ua.hipereats.application.OrderClosedException;
import pt.ua.hipereats.application.OrderNotFoundException;
import pt.ua.hipereats.application.OrderOfAnotherStoreException;
import pt.ua.hipereats.application.PasswordRejectedException;
import pt.ua.hipereats.application.PlatformMetricsUnavailableException;
import pt.ua.hipereats.application.ReservationExpiredException;
import pt.ua.hipereats.application.StoreNameAlreadyUsedException;
import pt.ua.hipereats.application.UseNotInProgressException;
import pt.ua.hipereats.domain.account.InvalidAccountException;
import pt.ua.hipereats.domain.booking.BookingNotFoundException;
import pt.ua.hipereats.domain.booking.BookingRefusedException;
import pt.ua.hipereats.domain.booking.ReservationNoLongerActiveException;
import pt.ua.hipereats.domain.fleet.ScooterCodeAlreadyUsedException;
import pt.ua.hipereats.domain.fleet.ScooterNotFoundException;
import pt.ua.hipereats.domain.fleet.ScooterStateChangeRefusedException;
import pt.ua.hipereats.domain.fleet.StoreAtCapacityException;
import pt.ua.hipereats.domain.fleet.StoreNotFoundException;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicketNotFoundException;
import pt.ua.hipereats.domain.maintenance.TicketAlreadyResolvedException;
import pt.ua.hipereats.domain.maintenance.TicketClosingForbiddenException;
import pt.ua.hipereats.domain.report.InvalidReportPeriodException;

/**
 * Error responses of the API as {@code ProblemDetail} ({@code application/problem+json}): the
 * exceptions of Spring MVC (invalid body, unknown resource, ...) through the base class, and the
 * refusals of the use cases here. A refusal by a business rule names the rule in {@code rule}.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    /**
     * Spring MVC answers some server errors itself (for example, a response that cannot be written as JSON), so no
     * exception reaches {@link RequestIdFilter}: their cause is logged here (HE-1427).
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception exception, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (status.is5xxServerError() && !RequestIdFilter.clientLeft(exception)) {
            logger.error("Server error answered by Spring MVC: " + status, exception);
        }
        return super.handleExceptionInternal(exception, body, headers, status, request);
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    ProblemDetail invalidCredentials(InvalidCredentialsException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, exception.getMessage());
    }

    @ExceptionHandler(AccountDeactivatedException.class)
    ProblemDetail accountDeactivated(AccountDeactivatedException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, exception.getMessage());
    }

    /**
     * Keycloak could not be reached (HE-195). The person did nothing wrong, so 503 and not 401: the
     * client can try again in a few seconds.
     */
    @ExceptionHandler(IdentityProviderUnavailableException.class)
    ProblemDetail identityProviderUnavailable(
            IdentityProviderUnavailableException exception, HttpServletRequest request) {
        logger.error("Identity provider unavailable", exception);
        String what = request.getRequestURI().startsWith("/api/v1/users")
                ? "Accounts cannot be created"
                : "Logging in is not available";
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE, what + " right now. Try again in a few seconds.");
    }

    /** Prometheus could not be read (HE-485): nobody did anything wrong, so 503. */
    @ExceptionHandler(PlatformMetricsUnavailableException.class)
    ProblemDetail platformMetricsUnavailable(PlatformMetricsUnavailableException exception) {
        logger.warn("Platform metrics unavailable: " + exception.getMessage());
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE,
                "The platform metrics cannot be read right now. Try again in a few seconds.");
    }

    /** The email is the login name, so two accounts cannot share it (HE-35). */
    @ExceptionHandler(EmailAlreadyUsedException.class)
    ProblemDetail emailAlreadyUsed(EmailAlreadyUsedException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }

    /** Invalid rules of use (HE-483): the detail says which value and its limits. */
    @ExceptionHandler(InvalidRulesOfUseException.class)
    ProblemDetail invalidRulesOfUse(InvalidRulesOfUseException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    /** Invalid data of a new account (HE-35): the detail says which. */
    @ExceptionHandler(InvalidAccountException.class)
    ProblemDetail invalidAccount(InvalidAccountException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    /** Invalid input, like any other field (HE-35); the detail says what the password needs. */
    @ExceptionHandler(PasswordRejectedException.class)
    ProblemDetail passwordRejected(PasswordRejectedException exception) {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "The password must have at least 8 characters and must not be the email.");
    }

    @ExceptionHandler(AccountNotFoundException.class)
    ProblemDetail accountNotFound(AccountNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    /** A rule of the account management (assumption, HE-36), so 422 as for the business rules. */
    @ExceptionHandler(CannotDeactivateOwnAccountException.class)
    ProblemDetail cannotDeactivateOwnAccount(CannotDeactivateOwnAccountException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, exception.getMessage());
    }

    /** As above: one admin always stays active (assumption, HE-36). */
    @ExceptionHandler(CannotDeactivateLastAdminException.class)
    ProblemDetail cannotDeactivateLastAdmin(CannotDeactivateLastAdminException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, exception.getMessage());
    }

    @ExceptionHandler(StoreAtCapacityException.class)
    ProblemDetail storeAtCapacity(StoreAtCapacityException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        problem.setTitle("Store at capacity");
        problem.setProperty("rule", "BR13");
        return problem;
    }

    @ExceptionHandler(StoreNotFoundException.class)
    ProblemDetail storeNotFound(StoreNotFoundException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problem.setTitle("Store not found");
        return problem;
    }

    /** Another store already has this name, whatever the case (HE-859). */
    @ExceptionHandler(StoreNameAlreadyUsedException.class)
    ProblemDetail storeNameAlreadyUsed(StoreNameAlreadyUsedException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Store name already used");
        return problem;
    }

    @ExceptionHandler(ScooterCodeAlreadyUsedException.class)
    ProblemDetail scooterCodeAlreadyUsed(ScooterCodeAlreadyUsedException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Scooter code already used");
        return problem;
    }

    @ExceptionHandler(ScooterNotFoundException.class)
    ProblemDetail scooterNotFound(ScooterNotFoundException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problem.setTitle("Scooter not found");
        return problem;
    }

    @ExceptionHandler(ScooterStateChangeRefusedException.class)
    ProblemDetail scooterStateChangeRefused(ScooterStateChangeRefusedException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Scooter state change refused");
        return problem;
    }

    /** A business rule refuses the booking (HE-32): 422, naming the rule. */
    @ExceptionHandler(BookingRefusedException.class)
    ProblemDetail bookingRefused(BookingRefusedException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        problem.setTitle("Booking refused");
        problem.setProperty("rule", e.rule());
        return problem;
    }

    /** No delivery order with this id (HE-215). */
    @ExceptionHandler(OrderNotFoundException.class)
    ProblemDetail orderNotFound(OrderNotFoundException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problem.setTitle("Delivery order not found");
        return problem;
    }

    /** The delivery order is for another store than the courier's (HE-215). */
    @ExceptionHandler(OrderOfAnotherStoreException.class)
    ProblemDetail orderOfAnotherStore(OrderOfAnotherStoreException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        problem.setTitle("Delivery order of another store");
        return problem;
    }

    /** Another booking already holds the delivery order (HE-215). */
    @ExceptionHandler(OrderAlreadyTakenException.class)
    ProblemDetail orderAlreadyTaken(OrderAlreadyTakenException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Delivery order already taken");
        return problem;
    }

    /** The delivery order is older than the open window (HE-215). */
    @ExceptionHandler(OrderClosedException.class)
    ProblemDetail orderClosed(OrderClosedException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Delivery order no longer open");
        return problem;
    }

    @ExceptionHandler({DeliveryRequiredException.class, DeliveryNotAllowedException.class})
    ProblemDetail invalidDelivery(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /** The courier's own reservation has expired (BR5): a state conflict, with its own message. */
    @ExceptionHandler(ReservationExpiredException.class)
    ProblemDetail reservationExpired(ReservationExpiredException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Reservation expired");
        problem.setProperty("rule", "BR5");
        return problem;
    }

    /**
     * The booking belongs to another courier: 403, for a use (HE-34) and a reservation (HE-38). Unlike GET of
     * a booking, this says it exists.
     */
    @ExceptionHandler(BookingOfAnotherCourierException.class)
    ProblemDetail bookingOfAnotherCourier(BookingOfAnotherCourierException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
        problem.setTitle("Booking belongs to another courier");
        return problem;
    }

    @ExceptionHandler(NoActiveUseException.class)
    ProblemDetail noActiveUse(NoActiveUseException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problem.setTitle("No use in progress");
        return problem;
    }

    /** The booking is a reservation, or a use already ended: no problem can be reported on it (HE-201). */
    @ExceptionHandler(UseNotInProgressException.class)
    ProblemDetail useNotInProgress(UseNotInProgressException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Use not in progress");
        return problem;
    }

    @ExceptionHandler(BookingNotFoundException.class)
    ProblemDetail bookingNotFound(BookingNotFoundException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problem.setTitle("Booking not found");
        return problem;
    }

    /** The reservation expired or became a use before it was cancelled (BR5): a state conflict. */
    @ExceptionHandler(ReservationNoLongerActiveException.class)
    ProblemDetail reservationNoLongerActive(ReservationNoLongerActiveException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Reservation no longer active");
        problem.setProperty("rule", "BR5");
        return problem;
    }

    @ExceptionHandler(MaintenanceTicketNotFoundException.class)
    ProblemDetail maintenanceTicketNotFound(MaintenanceTicketNotFoundException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problem.setTitle("Maintenance ticket not found");
        return problem;
    }

    /** A resolved ticket cannot be assigned again (HE-202): a state conflict. */
    @ExceptionHandler(TicketAlreadyResolvedException.class)
    ProblemDetail ticketAlreadyResolved(TicketAlreadyResolvedException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Ticket already resolved");
        return problem;
    }

    /** Only an operator, or the technician the ticket is assigned to, closes it (HE-203): forbidden otherwise. */
    @ExceptionHandler(TicketClosingForbiddenException.class)
    ProblemDetail ticketClosingForbidden(TicketClosingForbiddenException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
        problem.setTitle("Ticket closing forbidden");
        return problem;
    }

    /** A report period that ends before it starts, or has a day outside the years 1 to 9999 (HE-484). */
    @ExceptionHandler(InvalidReportPeriodException.class)
    ProblemDetail invalidReportPeriod(InvalidReportPeriodException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
        problem.setTitle("Invalid report period");
        return problem;
    }

    /** The account is not an active technician (HE-202): a business rule, so 422. */
    @ExceptionHandler(NotAnActiveTechnicianException.class)
    ProblemDetail notAnActiveTechnician(NotAnActiveTechnicianException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        problem.setTitle("Not an active technician");
        return problem;
    }

    /**
     * Another change of the same scooter holds its lock for longer than the lock timeout, or changed
     * it first. Nothing was changed, and the client can try again.
     */
    @ExceptionHandler(ConcurrencyFailureException.class)
    ProblemDetail concurrentChange(ConcurrencyFailureException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT, "Another change of the same resource is in progress; try again");
        problem.setTitle("Concurrent change");
        return problem;
    }
}
