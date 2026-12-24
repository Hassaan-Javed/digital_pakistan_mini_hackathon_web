/*
 * SafeHands ESP32 BLE Wearable — Reference Firmware
 * -------------------------------------------------
 * Uses the built-in ESP32 BLE Arduino library (no external libraries to install).
 * Matches SafeHands Android App EspProtocol exactly:
 *   Advertised Name : SafeHands-XXXX (last 4 hex digits of BLE MAC)
 *   Service UUID    : 7a1e0001-5afe-4a8d-9c3b-5afe4a9d0001
 *   Button Event    : 7a1e0002-5afe-4a8d-9c3b-5afe4a9d0001 (Notify, Read) -> 2 bytes [level 1..3, seq 0..255]
 *   Device Control  : 7a1e0003-5afe-4a8d-9c3b-5afe4a9d0001 (Write)        -> 1 byte  (0x00 off, 0x01 confirm, 0x02 error)
 *   Battery Service : 0x180F / 0x2A19 (Read, Notify)
 *
 * Wiring (active HIGH with internal pull-downs — works with simple ON/OFF switches or push buttons):
 *   GPIO 25 -> Button 1 (Warning)     to 3.3V
 *   GPIO 26 -> Button 2 (Danger)      to 3.3V
 *   GPIO 27 -> Button 3 (Catastrophe) to 3.3V
 *   GPIO 2  -> Optional status LED
 *   GPIO 4  -> Optional active buzzer
 *
 * Trigger behaviour:
 *   Fires immediately once whenever a button transitions OFF -> ON (50 ms debounce, no long press).
 *   Staying ON does not repeat; switching OFF and back ON triggers again.
 */

#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>

static const char* SERVICE_UUID      = "7a1e0001-5afe-4a8d-9c3b-5afe4a9d0001";
static const char* BUTTON_CHAR_UUID  = "7a1e0002-5afe-4a8d-9c3b-5afe4a9d0001";
static const char* CONTROL_CHAR_UUID = "7a1e0003-5afe-4a8d-9c3b-5afe4a9d0001";

static const uint8_t PIN_BTN_WARNING     = 25;
static const uint8_t PIN_BTN_DANGER      = 26;
static const uint8_t PIN_BTN_CATASTROPHE = 27;
static const uint8_t PIN_LED             = 2;
static const uint8_t PIN_BUZZER          = 4;

static const uint32_t DEBOUNCE_MS       = 50;
static const uint32_t OFFLINE_QUEUE_TTL = 60000;

struct ButtonState {
  uint8_t pin;
  uint8_t level;
  bool lastRaw;
  bool stableOn;
  uint32_t lastChangeMs;
};

static ButtonState buttons[3] = {
  { PIN_BTN_WARNING,     1, false, false, 0 },
  { PIN_BTN_DANGER,      2, false, false, 0 },
  { PIN_BTN_CATASTROPHE, 3, false, false, 0 },
};

static BLEServer* pServer = nullptr;
static BLECharacteristic* pButtonChar = nullptr;
static BLE2902* pButtonCccd = nullptr;
static BLECharacteristic* pBatteryChar = nullptr;

static bool deviceConnected = false;
static bool shouldRestartAdv = false;
static uint8_t seqCounter = 0;

// Offline buffer: keeps the latest press for 60 s if phone is disconnected.
static bool hasPendingPress = false;
static uint8_t pendingLevel = 0;
static uint8_t pendingSeq = 0;
static uint32_t pendingTimeMs = 0;

// Optional non-blocking LED/buzzer feedback
static uint32_t feedbackUntilMs = 0;

void triggerFeedback(uint8_t cmd) {
  if (cmd == 0x01) {
    digitalWrite(PIN_LED, HIGH);
    digitalWrite(PIN_BUZZER, HIGH);
    feedbackUntilMs = millis() + 200;
  } else if (cmd == 0x02) {
    digitalWrite(PIN_LED, HIGH);
    digitalWrite(PIN_BUZZER, HIGH);
    feedbackUntilMs = millis() + 600;
  } else {
    digitalWrite(PIN_LED, LOW);
    digitalWrite(PIN_BUZZER, LOW);
    feedbackUntilMs = 0;
  }
}

void sendButtonFrame(uint8_t level, uint8_t seq) {
  uint8_t payload[2] = { level, seq };
  pButtonChar->setValue(payload, 2);
  if (deviceConnected && pButtonCccd != nullptr && pButtonCccd->getNotifications()) {
    pButtonChar->notify();
    Serial.printf("[BLE] Sent level=%u seq=%u\n", level, seq);
    hasPendingPress = false;
  } else {
    hasPendingPress = true;
    pendingLevel = level;
    pendingSeq = seq;
    pendingTimeMs = millis();
    Serial.printf("[BLE] Buffered offline press level=%u seq=%u\n", level, seq);
  }
}

class SafeHandsServerCallbacks : public BLEServerCallbacks {
  void onConnect(BLEServer* s) override {
    deviceConnected = true;
    Serial.println("[BLE] Phone connected");
  }
  void onDisconnect(BLEServer* s) override {
    deviceConnected = false;
    shouldRestartAdv = true;
    Serial.println("[BLE] Phone disconnected");
  }
};

class ControlCharCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic* c) override {
    if (c->getLength() > 0 && c->getData() != nullptr) {
      triggerFeedback(c->getData()[0]);
    }
  }
};

void setup() {
  Serial.begin(115200);
  pinMode(PIN_LED, OUTPUT);
  pinMode(PIN_BUZZER, OUTPUT);
  digitalWrite(PIN_LED, LOW);
  digitalWrite(PIN_BUZZER, LOW);

  for (auto& b : buttons) {
    pinMode(b.pin, INPUT_PULLDOWN);
    // Read initial switch state so an ON/OFF switch left ON at boot doesn't false-trigger.
    bool initialOn = (digitalRead(b.pin) == HIGH);
    b.lastRaw = initialOn;
    b.stableOn = initialOn;
    b.lastChangeMs = millis();
  }

  // Derive a unique SafeHands-XXXX name from the ESP32 eFuse MAC and init BLE once.
  uint64_t chipId = ESP.getEfuseMac();
  char devName[20];
  snprintf(devName, sizeof(devName), "SafeHands-%04X", static_cast<uint16_t>(chipId >> 32));
  BLEDevice::init(devName);

  pServer = BLEDevice::createServer();
  pServer->setCallbacks(new SafeHandsServerCallbacks());

  BLEService* pService = pServer->createService(SERVICE_UUID);
  pButtonChar = pService->createCharacteristic(
      BUTTON_CHAR_UUID,
      BLECharacteristic::PROPERTY_READ | BLECharacteristic::PROPERTY_NOTIFY);
  pButtonCccd = new BLE2902();
  pButtonChar->addDescriptor(pButtonCccd);
  uint8_t initPayload[2] = { 0, 0 };
  pButtonChar->setValue(initPayload, 2);

  BLECharacteristic* pControlChar = pService->createCharacteristic(
      CONTROL_CHAR_UUID,
      BLECharacteristic::PROPERTY_WRITE);
  pControlChar->setCallbacks(new ControlCharCallbacks());
  pService->start();

  // Optional standard Battery Service (0x180F / 0x2A19)
  BLEService* pBatteryService = pServer->createService(BLEUUID((uint16_t)0x180F));
  pBatteryChar = pBatteryService->createCharacteristic(
      BLEUUID((uint16_t)0x2A19),
      BLECharacteristic::PROPERTY_READ | BLECharacteristic::PROPERTY_NOTIFY);
  pBatteryChar->addDescriptor(new BLE2902());
  uint8_t batteryPct = 100;
  pBatteryChar->setValue(&batteryPct, 1);
  pBatteryService->start();

  BLEAdvertising* pAdv = BLEDevice::getAdvertising();
  pAdv->addServiceUUID(SERVICE_UUID);
  pAdv->setScanResponse(true);
  pAdv->setMinPreferred(0x06);
  pAdv->setMaxPreferred(0x12);
  BLEDevice::startAdvertising();

  Serial.printf("[BLE] Advertising as %s\n", devName);
}

void loop() {
  uint32_t now = millis();

  if (shouldRestartAdv) {
    shouldRestartAdv = false;
    delay(200);
    BLEDevice::startAdvertising();
    Serial.println("[BLE] Advertising restarted");
  }

  // Flush any buffered offline button press as soon as the phone enables notifications.
  if (hasPendingPress && deviceConnected && pButtonCccd != nullptr && pButtonCccd->getNotifications()) {
    if (now - pendingTimeMs <= OFFLINE_QUEUE_TTL) {
      sendButtonFrame(pendingLevel, pendingSeq);
    } else {
      hasPendingPress = false;
    }
  }

  if (feedbackUntilMs > 0 && now >= feedbackUntilMs) {
    digitalWrite(PIN_LED, LOW);
    digitalWrite(PIN_BUZZER, LOW);
    feedbackUntilMs = 0;
  }

  for (auto& b : buttons) {
    bool rawOn = (digitalRead(b.pin) == HIGH);
    if (rawOn != b.lastRaw) {
      b.lastRaw = rawOn;
      b.lastChangeMs = now;
    }

    if ((now - b.lastChangeMs) >= DEBOUNCE_MS && rawOn != b.stableOn) {
      b.stableOn = rawOn;
      if (b.stableOn) {
        // Trigger immediately once on OFF -> ON transition (no long-press required).
        seqCounter = static_cast<uint8_t>(seqCounter + 1);
        triggerFeedback(0x01);
        sendButtonFrame(b.level, seqCounter);
      }
    }
  }

  delay(10);
}
