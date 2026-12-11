package com.progyan.tiffinly.ui.component;

import com.progyan.tiffinly.ui.i18n.Strings;
import java.util.Optional;
import javafx.stage.Window;

/**
 * The two questions an order action can ask: confirm an unpaid completion, and ask
 * why an order is cancelled.
 *
 * <p>The kitchen and the orders screen use the same dialogs through this interface, so
 * a screen test can answer without opening a window.
 */
public interface OrderPrompts {

    boolean confirmUnpaid(Window owner, Strings strings);

    Optional<String> cancelReason(Window owner, Strings strings);

    /** The real dialogs, owned by the given window. */
    static OrderPrompts standard() {
        return new OrderPrompts() {
            @Override
            public boolean confirmUnpaid(Window owner, Strings strings) {
                return OrderDialogs.confirmUnpaid(owner, strings);
            }

            @Override
            public Optional<String> cancelReason(Window owner, Strings strings) {
                return OrderDialogs.cancelReason(owner, strings);
            }
        };
    }
}
