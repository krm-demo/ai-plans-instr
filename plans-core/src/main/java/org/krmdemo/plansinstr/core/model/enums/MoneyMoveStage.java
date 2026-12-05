package org.krmdemo.plansinstr.core.model.enums;

import java.util.List;

/**
 * The money move: the two stages after the cash sweep, which move {@code sweptAmt}. Out of the scope of the cash
 * sweep (not implemented here); the money-move status says which pair, and in which order.
 *
 * <ul>
 *   <li>{@code SWEPT_IN}: {@link #TRADE_SWEPT_IN}, then {@link #TRANSFER_SWEPT_IN}: sell in the investment account,
 *       then transfer the money to the DDA;</li>
 *   <li>{@code SWEPT_OUT}: {@link #TRANSFER_SWEPT_OUT}, then {@link #TRADE_SWEPT_OUT}: transfer the excess from the
 *       DDA, then buy in the investment account.</li>
 * </ul>
 */
public enum MoneyMoveStage {

    /** {@code TradeSweptInStage}: sell {@code sweptAmt} in the investment account. */
    TRADE_SWEPT_IN,
    /** {@code TransferSweptInStage}: transfer {@code sweptAmt} to the DDA. */
    TRANSFER_SWEPT_IN,
    /** {@code TransferSweptOutStage}: transfer {@code sweptAmt} from the DDA. */
    TRANSFER_SWEPT_OUT,
    /** {@code TradeSweptOutStage}: buy for {@code sweptAmt} in the investment account. */
    TRADE_SWEPT_OUT;

    /** The stages, in order, that an execution in {@code status} is forwarded to; empty for any other status. */
    public static List<MoneyMoveStage> after(AuditStatus status) {
        return switch (status) {
            case SWEPT_IN -> List.of(TRADE_SWEPT_IN, TRANSFER_SWEPT_IN);
            case SWEPT_OUT -> List.of(TRANSFER_SWEPT_OUT, TRADE_SWEPT_OUT);
            case null, default -> List.of();
        };
    }
}
