import logging.ConsoleSink;
import logging.Level;
import logging.Logger;

public class Main {
    public static void main(String[] args) {
        Logger log = new Logger("OrderService", Level.INFO, new ConsoleSink());
        log.debug("checking stock");     // should NOT print
        log.info("Order placed");        // prints
        log.error("Payment failed");
    }
}