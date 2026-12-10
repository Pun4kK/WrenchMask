#include <BLE.h>
#include <atomic>

// Arduino-ESP32 4.x BLE API.
const char* EMG_SERVICE = "ca713100-31df-4eed-9291-342981d73100";
const char* EMG_STATE = "ca713101-31df-4eed-9291-342981d73100";
BLEServer emgServer;
BLEService emgService;
BLECharacteristic stateCharacteristic;
std::atomic<bool> emgConnected(false);
std::atomic<bool> restartAdvertising(false);
unsigned long lastBleReport = 0;
bool bluetoothReady = false;

void setupBluetooth() {
  if (!BLE.begin("Wrench-EMG")) {
    Serial.println("BLE initialization failed");
    return;
  }
  emgServer = BLE.createServer();
  emgServer.onConnect([](BLEServer server, const BLEConnInfo &info) {
    emgConnected.store(true);
  });
  emgServer.onDisconnect([](BLEServer server, const BLEConnInfo &info, uint8_t reason) {
    emgConnected.store(false);
    restartAdvertising.store(true);
  });
  emgService = emgServer.createService(EMG_SERVICE);
  stateCharacteristic = emgService.createCharacteristic(
      EMG_STATE, BLEProperty::Read | BLEProperty::Notify, BLEPermission::ReadOpen);
  uint8_t initial[] = {1, 0, 0, 0};
  stateCharacteristic.setValue(initial, sizeof(initial));
  if (!emgServer.start()) {
    Serial.println("BLE server start failed");
    return;
  }
  BLEAdvertising advertising = BLE.getAdvertising();
  advertising.addServiceUUID(EMG_SERVICE);
  bluetoothReady = (bool)advertising.start();
  if (!bluetoothReady) Serial.println("BLE advertising failed");
}
// XIAO ESP32-C3: MyoWare ENV -> D1/A1, VIN -> 3V3, GND -> GND.
// Calibration is specific to the current electrode placement.
// Disconnect electrodes from skin before programming.
// During measurements use battery-only power or suitable USB isolation.
const int EMG_PIN = A1;
const int SMILE_ON = 800;
const int SMILE_OFF = 600;
const unsigned long ON_HOLD_MS = 150;
const unsigned long OFF_HOLD_MS = 300;

unsigned long lastSample = 0;
unsigned long lastReport = 0;
unsigned long candidateSince = 0;
bool candidatePending = false;
bool smiling = false;
bool initialized = false;
float smoothed = 0;

void setup() {
  Serial.begin(115200);
  pinMode(EMG_PIN, INPUT);
  analogReadResolution(12);
  setupBluetooth();
}

void loop() {
  unsigned long now = millis();
  if (bluetoothReady && restartAdvertising.exchange(false)) BLE.getAdvertising().start();
  if (now - lastSample < 10) return;
  lastSample = now;
  int envelope = analogRead(EMG_PIN);
  if (!initialized) {
    smoothed = envelope;
    initialized = true;
  } else {
    smoothed += 0.2f * (envelope - smoothed);
  }

  bool crossed = smiling ? smoothed < SMILE_OFF : smoothed > SMILE_ON;
  if (!crossed) {
    candidatePending = false;
  } else {
    if (!candidatePending) {
      candidatePending = true;
      candidateSince = now;
    }
    unsigned long holdMs = smiling ? OFF_HOLD_MS : ON_HOLD_MS;
    if (now - candidateSince >= holdMs) {
      smiling = !smiling;
      candidatePending = false;
    }
  }

  // Heartbeat recovers initial state and lets the app detect stale data.
  if (bluetoothReady && now - lastBleReport >= 250) {
    lastBleReport = now;
    uint16_t level = (uint16_t)smoothed;
    uint8_t packet[] = {1, (uint8_t)(smiling ? 1 : 0),
                        (uint8_t)(level & 255), (uint8_t)(level >> 8)};
    stateCharacteristic.setValue(packet, sizeof(packet));
    if (emgConnected.load()) stateCharacteristic.notify();
  }

  if (now - lastReport >= 50) {
    lastReport = now;
    Serial.print("ENV:");
    Serial.print(envelope);
    Serial.print("\tSmooth:");
    Serial.print((int)smoothed);
    Serial.print("\tSmile:");
    Serial.println(smiling ? 1200 : 0);
  }
}


