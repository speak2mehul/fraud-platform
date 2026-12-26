package dev.fraudplatform.generator;

import java.util.Random;
import java.util.UUID;

/** Ids drawn from the seeded random, so a run can be replayed exactly. */
final class SyntheticIds {

    private static final char[] ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();

    private SyntheticIds() {
    }

    static String txn(Random rnd) {
        return "TXN-" + new UUID(rnd.nextLong(), rnd.nextLong());
    }

    static String beneficiary(Random rnd) {
        StringBuilder sb = new StringBuilder("BEN-");
        for (int i = 0; i < 8; i++) {
            sb.append(ALPHABET[rnd.nextInt(ALPHABET.length)]);
        }
        return sb.toString();
    }
}
