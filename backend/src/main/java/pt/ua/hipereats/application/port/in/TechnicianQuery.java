package pt.ua.hipereats.application.port.in;

import java.util.List;
import pt.ua.hipereats.domain.account.UserAccount;

/** Inbound port: the technicians an operator can assign a maintenance ticket to (HE-202). */
public interface TechnicianQuery {

    /** The active accounts of the role TECHNICIAN, whatever their store (team decision of 1 Dec), ordered by email. */
    List<UserAccount> activeTechnicians();
}
