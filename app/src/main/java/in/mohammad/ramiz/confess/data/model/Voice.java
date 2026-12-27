package in.mohammad.ramiz.confess.data.model;

/** A voice confession: how long, its shape (48 bars, 0-9a-v), and whether the writer put words with it. */
public class Voice {
    public int ms;
    public String wave;
    public boolean words;
}
