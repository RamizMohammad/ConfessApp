package in.mohammad.ramiz.confess.data.model;

/** POST users/me/conmoji: a scanned Conmoji's face numbers (JSON), or "" to forget them. */
public class ConmojiRequest {
    public final String conmoji;

    public ConmojiRequest(String conmoji) {
        this.conmoji = conmoji;
    }
}
