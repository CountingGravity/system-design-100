package logging;

import org.junit.jupiter.api.Test;

class LoggerTest {

    @Test
    void debugIsSkippedWhenLevelIsInfo() {
        //MemorySink sink = new MemorySink();
       // Logger log = new Logger("Test", Level.INFO, sink);
        // TODO: call debug, then assert the sink has no lines
    }

    @Test
    void errorIsWrittenWhenLevelIsInfo() {
        // TODO: one line, contains "ERROR" and "boom"
    }

    @Test
    void levelsAreOrderedBySeverity() {
        // TODO: TRACE < DEBUG < INFO < WARN < ERROR, each pair with compareTo
    }
}