package pt.ua.hipereats.application.port.in;

/** Inbound port: the unlock commands with no acknowledgement in time are sent again (BR12, HE-196). */
public interface ResendUnlockCommandsUseCase {

    /** Resends every command whose wait has ended, or gives it up after its last attempt. */
    void resendDue();
}
