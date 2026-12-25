package in.mohammad.ramiz.confess.data.model;

/** The account's gender as the server stores it (server 4.17). Optional; only its owner ever sees it. */
public final class Gender {

    public static final String FEMALE = "female";
    public static final String MALE = "male";
    /** Not said; sent to users/me/details it removes the saved one. */
    public static final String NONE = "";

    private Gender() { }
}
