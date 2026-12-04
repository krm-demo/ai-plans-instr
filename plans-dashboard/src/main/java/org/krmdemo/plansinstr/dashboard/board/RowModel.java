package org.krmdemo.plansinstr.dashboard.board;

import java.util.Map;

/**
 * What the page binds for one execution, computed in Java so the page's script only copies
 * values into placeholders:
 * <ul>
 *   <li>{@code text}: element {@code [data-text=k]} inside the row gets {@code text[k]} as its text;</li>
 *   <li>{@code vars}: the row gets the CSS custom property {@code --k}; a {@code null} removes it and
 *       sets the attribute {@code data-no-k}, so CSS can hide what is not known yet.</li>
 * </ul>
 * Positions are computed by CSS from these numbers (for example
 * {@code left: calc((var(--x) - var(--min)) / var(--range) * 100%)}).
 *
 * @param key    the row's key in every view: the execution id
 * @param lane   the Time-Line lane: the plan id
 * @param status the audit status, as the row's {@code data-status}
 * @param phase  the phase, as the row's {@code data-phase}
 * @param text   texts by placeholder name
 * @param vars   numbers by CSS property name (without {@code --})
 */
public record RowModel(String key, String lane, String status, String phase,
                       Map<String, String> text, Map<String, Double> vars) {
}
