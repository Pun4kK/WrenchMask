#include <BLE.h>
#include <atomic>

// Arduino-ESP32 4.x, board XIAO_ESP32C3. USB power, antenna attached.
// Each button connects its input to common GND. No battery connections.
const uint8_t pins[] = {D1, D2, D3, D4, D5, D6};
const char* SERVICE = "ca713200-31df-4eed-9291-342981d73200";
const char* STATE = "ca713201-31df-4eed-9291-342981d73200";
BLEServer server;
BLEService service;
BLECharacteristic state;
std::atomic<bool> connected(false), restartAdvertising(false);
bool bluetoothReady = false;
bool lastRead[6], stable[6];
unsigned long changedAt[6];
unsigned long lastReport = 0;
uint8_t packet[7] = {1, 0, 0, 0, 0, 0, 0};

void setup() {
  Serial.begin(115200);
  for (int i = 0; i < 6; i++) {
    pinMode(pins[i], INPUT_PULLUP);
    lastRead[i] = stable[i] = digitalRead(pins[i]);
    changedAt[i] = millis();
  }
  if (!BLE.begin("Wrench-Remote")) {
    Serial.println("BLE initialization failed");
    return;
  }
  server = BLE.createServer();
  server.onConnect([](BLEServer s, const BLEConnInfo &info) { connected.store(true); });
  server.onDisconnect([](BLEServer s, const BLEConnInfo &info, uint8_t reason) {
    connected.store(false);
    restartAdvertising.store(true);
  });
  service = server.createService(SERVICE);
  state = service.createCharacteristic(STATE,
      BLEProperty::Read | BLEProperty::Notify, BLEPermission::ReadOpen);
  state.setValue(packet, sizeof(packet));
  if (!server.start()) { Serial.println("BLE server start failed"); return; }
  BLEAdvertising advertising = BLE.getAdvertising();
  advertising.addServiceUUID(SERVICE);
  bluetoothReady = (bool)advertising.start();
  Serial.println(bluetoothReady ? "Wrench-Remote ready" : "BLE advertising failed");
}

void loop() {
  const unsigned long now = millis();
  if (bluetoothReady && restartAdvertising.exchange(false)) BLE.getAdvertising().start();
  bool changed = false;
  for (int i = 0; i < 6; i++) {
    const bool reading = digitalRead(pins[i]);
    if (reading != lastRead[i]) { lastRead[i] = reading; changedAt[i] = now; }
    if (reading != stable[i] && now - changedAt[i] >= 30) {
      stable[i] = reading;
      if (reading == LOW) {
        ++packet[i + 1];
        changed = true;
        Serial.print("K"); Serial.print(i + 1); Serial.println(" PRESSED");
      }
    }
  }
  if (bluetoothReady && (changed || now - lastReport >= 250)) {
    lastReport = now;
    state.setValue(packet, sizeof(packet));
    if (connected.load()) state.notify();
  }
  delay(1);
}
