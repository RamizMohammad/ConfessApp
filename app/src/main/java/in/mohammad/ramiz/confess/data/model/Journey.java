package in.mohammad.ramiz.confess.data.model;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/** GET /journey — the 4-week plan: 7 tasks a week, one a day, points (not money). */
public class Journey {
    public static final String LOCKED = "locked", OPEN = "open", DONE = "done", MISSED = "missed";

    public String startedOn;
    /** 1–28; more = the Journey is over. */
    public int day;
    public int week;
    public boolean finished;
    public int points;
    public int maxPoints;
    public int doneCount;
    public int weekBonus;
    public int journeyBonus;
    public boolean journeyBonusEarned;
    @Nullable public Today today;
    public List<Week> weeks = new ArrayList<>();
    @Nullable public Rewards rewards;

    public static class Today {
        public int day;
        public String title;
        public String hint;
        public int points;
        public boolean done;
    }

    public static class Week {
        public int week;
        public String theme;
        public int bonus;
        public boolean bonusEarned;
        public List<Task> tasks = new ArrayList<>();
    }

    public static class Task {
        public int day;
        public String key;
        public String title;
        public String hint;
        public int points;
        public int goal;
        public String state;
        public String unlocksOn;
        public boolean today;
    }

    public static class Rewards {
        public String status;
        @Nullable public String note;
    }
}
