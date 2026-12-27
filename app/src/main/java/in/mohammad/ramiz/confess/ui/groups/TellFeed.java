package in.mohammad.ramiz.confess.ui.groups;

import android.app.Activity;
import android.view.LayoutInflater;

import androidx.annotation.NonNull;

import java.util.function.Consumer;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Groups;
import in.mohammad.ramiz.confess.data.repo.GroupsRepository;
import in.mohammad.ramiz.confess.databinding.PopGroupTellBinding;
import in.mohammad.ramiz.confess.ui.components.Pop;
import in.mohammad.ramiz.confess.ui.components.Say;

/** Before a group goes on the feed: the card as it will stand there, and what it means. */
final class TellFeed {

    private TellFeed() { }

    static void ask(@NonNull Activity a, @NonNull Groups.Whole g, @NonNull Consumer<Groups.Whole> done) {
        PopGroupTellBinding v = PopGroupTellBinding.inflate(LayoutInflater.from(a));
        Pop pop = new Pop(a, v.getRoot());
        Groups.Card c = new Groups.Card();
        c.id = g.id;
        c.name = g.name;
        c.line = g.line;
        c.mood = g.mood;
        c.people = g.people;
        c.awake = g.awake;
        for (Groups.Person p : g.members) if (p.alias == null && c.faces.size() < 4) c.faces.add(p.face);   // never a Confess face
        GroupCards.bind(v.preview, c, null);
        v.most.setText(a.getString(R.string.group_tell_most, g.most));
        v.no.setOnClickListener(x -> pop.dismiss());
        v.go.setOnClickListener(x -> {
            v.go.setEnabled(false);
            new GroupsRepository().tell(g.id, new ApiCallback<Groups.Whole>() {
                @Override public void onSuccess(Groups.Whole now) {
                    pop.dismiss();
                    if (!GroupUi.alive(a)) return;
                    Haptics.click(a);
                    Say.ok(a, R.string.group_told);
                    done.accept(now);
                }
                @Override public void onError(ApiException e) {
                    v.go.setEnabled(true);
                    if (GroupUi.alive(a)) Say.bad(a, e.is("RATE_LIMITED") ? a.getString(R.string.group_tell_row_done)
                            : e.is("FORBIDDEN") ? a.getString(R.string.group_looking) : GroupUi.wrong(a, e));
                }
            });
        });
        pop.show(null, false);
    }
}
