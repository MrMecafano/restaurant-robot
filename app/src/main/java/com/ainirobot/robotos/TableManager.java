package com.ainirobot.robotos;

import java.util.Arrays;
import java.util.List;

public class TableManager {

    public enum Status { EMPTY, OCCUPIED }

    public static class Table {
        public final String locationName;
        public final String label;
        public Status status = Status.EMPTY;

        public Table(String locationName, String label) {
            this.locationName = locationName;
            this.label = label;
        }
    }

    private static final TableManager INSTANCE = new TableManager();
    public static TableManager getInstance() { return INSTANCE; }

    private final List<Table> tables = Arrays.asList(
        new Table("table_1", "Table 1"),
        new Table("table_2", "Table 2"),
        new Table("table_3", "Table 3"),
        new Table("table_4", "Table 4"),
        new Table("table_5", "Table 5"),
        new Table("table_6", "Table 6")
    );

    private TableManager() {}

    public List<Table> getTables() { return tables; }

    public void setOccupied(String locationName) {
        for (Table t : tables) {
            if (t.locationName.equals(locationName)) { t.status = Status.OCCUPIED; return; }
        }
    }

    public void setEmpty(String locationName) {
        for (Table t : tables) {
            if (t.locationName.equals(locationName)) { t.status = Status.EMPTY; return; }
        }
    }

    public boolean allOccupied() {
        for (Table t : tables) {
            if (t.status == Status.EMPTY) return false;
        }
        return true;
    }
}
