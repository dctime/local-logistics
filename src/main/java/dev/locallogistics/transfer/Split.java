package dev.locallogistics.transfer;

import java.util.Arrays;
import java.util.stream.IntStream;

/** Ways of sharing an amount among places with some room each. */
final class Split {
    private Split() {}

    /** Shares amount out evenly, starting at turn. What does not fit into one goes to the others. */
    static long[] even(long[] room, int turn, long amount) {
        int n = room.length;
        long[] result = new long[n];
        long left = amount;
        while (left > 0) {
            int open = 0;
            for (int i = 0; i < n; i++) {
                open += result[i] < room[i] ? 1 : 0;
            }
            if (open == 0) {
                break;
            }
            long each = Math.max(1, left / open);
            for (int step = 0; step < n && left > 0; step++) {
                int i = (turn + step) % n;
                long given = Math.min(Math.min(each, left), room[i] - result[i]);
                if (given > 0) {
                    result[i] += given;
                    left -= given;
                }
            }
        }
        return result;
    }

    /**
     * The most that can be dealt out one at a time, starting at turn, before it is the turn of a full place.
     * Counting turns instead of asking for equal amounts lets single items through as well.
     */
    static long strictTotal(long[] room, int turn, long amount) {
        int n = room.length;
        long total = amount;
        for (int i = 0; i < n; i++) {
            long position = Math.floorMod(i - turn, n);
            long most = room[i] > (Long.MAX_VALUE - position) / n ? Long.MAX_VALUE : room[i] * n + position;
            total = Math.min(total, most);
        }
        return total;
    }

    /** Fills the places with the lowest rank before any others get something. Equal ones share evenly. */
    static long[] byRank(long[] room, long[] ranks, int turn, long amount) {
        long[] result = new long[room.length];
        long left = amount;
        for (long rank : Arrays.stream(ranks).sorted().distinct().toArray()) {
            if (left <= 0) {
                break;
            }
            int[] members = IntStream.range(0, room.length).filter(i -> ranks[i] == rank).toArray();
            long[] split = even(Arrays.stream(members).mapToLong(i -> room[i]).toArray(), turn % members.length, left);
            for (int i = 0; i < members.length; i++) {
                result[members[i]] = split[i];
                left -= split[i];
            }
        }
        return result;
    }
}
