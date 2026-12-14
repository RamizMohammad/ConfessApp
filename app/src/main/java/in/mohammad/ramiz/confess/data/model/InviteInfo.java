package in.mohammad.ramiz.confess.data.model;

import androidx.annotation.Nullable;

/** GET invites/me — my share-card code, its link, and how many friends joined with it. */
public class InviteInfo {
    @Nullable public String code;
    @Nullable public String link;
    public int joined;
}
