package com.smartcampus.store;

import com.smartcampus.model.Room;
import com.smartcampus.model.Sensor;
import com.smartcampus.model.SensorReading;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class DataStore {

    // Single shared instance across the whole app
    private static final DataStore INSTANCE = new DataStore();

    public static DataStore getInstance() {
        return INSTANCE;
    }

    // Private constructor — no one can create another DataStore
    private DataStore() {}

    // All rooms stored by their ID
    private final Map<String, Room> rooms = new ConcurrentHashMap<>();

    // All sensors stored by their ID
    private final Map<String, Sensor> sensors = new ConcurrentHashMap<>();

    // All readings stored by sensorId → list of readings
    private final Map<String, List<SensorReading>> readings = new ConcurrentHashMap<>();

    // --- Room methods ---
    public Map<String, Room> getRooms() { return rooms; }

    public Room getRoom(String id) { return rooms.get(id); }

    public void addRoom(Room room) { rooms.put(room.getId(), room); }

    public void deleteRoom(String id) { rooms.remove(id); }

    public boolean roomExists(String id) { return rooms.containsKey(id); }

    // --- Sensor methods ---
    public Map<String, Sensor> getSensors() { return sensors; }

    public Sensor getSensor(String id) { return sensors.get(id); }

    public void addSensor(Sensor sensor) { sensors.put(sensor.getId(), sensor); }

    public void deleteSensor(String id) { sensors.remove(id); }

    public boolean sensorExists(String id) { return sensors.containsKey(id); }

    // --- Reading methods ---
    public List<SensorReading> getReadings(String sensorId) {
        return readings.getOrDefault(sensorId, new ArrayList<>());
    }

    public void addReading(String sensorId, SensorReading reading) {
        readings.computeIfAbsent(sensorId, k -> new ArrayList<>()).add(reading);
    }
}