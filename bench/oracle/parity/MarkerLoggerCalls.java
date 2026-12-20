import org.slf4j.LoggerFactory;
import org.slf4j.MarkerFactory;
import org.apache.logging.log4j.LogManager;

public final class MarkerLoggerCalls {
    static int conversions;

    public String toString() {
        conversions++;
        return "value";
    }

    public static int check() {
        var logger = LoggerFactory.getLogger("example");
        var other = LogManager.getLogger("example");
        Object value = new MarkerLoggerCalls();
        if (logger instanceof org.apache.logging.log4j.Logger) return -1;
        if (other instanceof org.slf4j.Logger) return -2;
        if (logger.isDebugEnabled()) return -3;
        logger.debug(MarkerFactory.getMarker("inventory"), "{} {}", value, value);
        logger.debug(null, "{}", value, "tail");
        return conversions == 0 && logger.getName().equals(other.getName()) ? 1 : -4;
    }

    public static void main(String[] args) {
        System.out.println(check());
    }
}
