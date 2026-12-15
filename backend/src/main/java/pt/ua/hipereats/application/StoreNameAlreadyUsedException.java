package pt.ua.hipereats.application;

/** Another store already has this name, whatever the case (HE-859). */
public class StoreNameAlreadyUsedException extends RuntimeException {

    public StoreNameAlreadyUsedException(String name) {
        super("A store named \"" + name + "\" already exists");
    }
}
