/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.logic;

import sbs.modid.client.economy.ahflipprofit.logic.AhFlipChat;
import sbs.modid.client.economy.ahflipprofit.model.AhFlipProfitData.Lot;
import sbs.modid.client.economy.auctions.logic.FlipDeskFlips.Prices;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What became of each Confirm pressed on the AH Flip Screen. The press proves nothing: when somebody
 * else was faster the server refunds the coins, so only its chat line decides. Recorded endings:
 * <pre>
 * You purchased Glacite Chestplate for 40,000 coins!
 *
 * There was an error with the auction house! (AUCTION_EXPIRED_OR_NOT_FOUND)
 * Escrow refunded 40,000 coins for BIN Auction Buy!
 * </pre>
 * Never both. Neither line names the auction, so the price ties it to the press, oldest press first.
 * A bought flip's selling prices are kept for this session. Client thread only.
 */
public final class FlipDeskPurchases {

    private static final int MAX = 100;
    /** Without either line for this long the press did not reach the auction. */
    static final long ANSWER_MS = 15_000L;
    /** The tracker books the same chat line, so both times are all but equal. */
    private static final long SAME_LINE_MS = 1_000L;
    private static final Pattern REFUNDED = Pattern.compile("^Escrow refunded ([0-9][0-9,]*) coins for BIN Auction Buy!$");

    /** Chat prefilter for {@link #onChat}. */
    public static final String[] LITERALS = {"You purchased ", "Escrow refunded "};

    /** The whole answer to {@code /viewauction} for an auction that is sold or taken down; no menu opens. */
    public static final String NOT_FOUND = "This auction wasn't found!";

    /** How a purchase ended. */
    public enum Result { BOUGHT, REFUNDED, NO_ANSWER }

    /** One Confirm press. */
    public record Attempt(String id, String name, long price, Prices sell, long at) {
    }

    public record Outcome(Result result, Attempt attempt) {
    }

    private record Bought(long price, Prices sell, long at) {
    }

    private final List<Attempt> waiting = new ArrayList<>();
    private final List<Bought> bought = new ArrayList<>();

    /** The player pressed Confirm for this flip. */
    public void pressed(String id, String name, long price, Prices sell, long now) {
        waiting.add(new Attempt(id, name, price, sell, now));
    }

    /** One colour-stripped chat line; the purchase it ends, or null. */
    public Outcome onChat(String plain, long now) {
        if (plain == null) {
            return null;
        }
        String line = plain.strip();
        Matcher refund = REFUNDED.matcher(line);
        if (refund.matches()) {
            Attempt attempt = take(Long.parseLong(refund.group(1).replace(",", "")));
            return attempt == null ? null : new Outcome(Result.REFUNDED, attempt);
        }
        if (!(AhFlipChat.parse(line) instanceof AhFlipChat.Purchased purchase)) {
            return null;
        }
        Attempt attempt = take(purchase.price());
        if (attempt == null) {
            return null;
        }
        bought.add(new Bought(attempt.price(), attempt.sell(), now));
        if (bought.size() > MAX) {
            bought.remove(0);
        }
        return new Outcome(Result.BOUGHT, attempt);
    }

    private Attempt take(long price) {
        for (Iterator<Attempt> it = waiting.iterator(); it.hasNext(); ) {
            Attempt attempt = it.next();
            if (attempt.price() == price) {
                it.remove();
                return attempt;
            }
        }
        return null;
    }

    /** The oldest press that was never answered, once; null while there is none. */
    public Outcome expired(long now) {
        if (waiting.isEmpty() || now - waiting.get(0).at() < ANSWER_MS) {
            return null;
        }
        return new Outcome(Result.NO_ANSWER, waiting.remove(0));
    }

    /** The selling prices the flip was listed with, or null when this lot was not bought here. */
    public Prices pricesFor(Lot lot) {
        for (int i = bought.size() - 1; i >= 0; i--) {
            Bought b = bought.get(i);
            if (b.price() == lot.cost && Math.abs(lot.boughtAt - b.at()) <= SAME_LINE_MS) {
                return b.sell();
            }
        }
        return null;
    }
}
