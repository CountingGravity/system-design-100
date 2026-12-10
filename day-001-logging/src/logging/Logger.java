import java.time.Instant;

public class Logger {
    private final String name;
    private final Level level;

    public Logger(String name, Level level) {
        this.name = name;
        this.level = level;
    }

    public void debug(String msg) {
        log(Level.DEBUG, msg);
    }

    public void info(String msg) {
        log(Level.INFO, msg);
    }

    public void warn(String msg) {
        log(Level.WARN, msg);
    }
    public void error(String msg) {
        log(Level.ERROR, msg);
    }

    private void log(Level msgLevel, String msg) {
        if(isEnabled(msgLevel)){
            System.out.println(Instant.now() + " " + msgLevel + " [" + this.name + "] " + msg);
        }
    }
    public boolean isEnabled(Level level) { return level.compareTo(this.level) >= 0; }
}

