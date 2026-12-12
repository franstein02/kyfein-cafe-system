import os
import numpy as np
import tensorflow as tf

np.random.seed(42)
tf.random.set_seed(42)

# Generate 3,600 realistic cafe stock scenarios for 5 normalized inputs:
# 0: stock_ratio_norm     = clamp(total_stock / max(min_stock, 1), 0, 3) / 3
# 1: usage_pressure_norm  = clamp(daily_usage / max(total_stock, 1), 0, 2) / 2
# 2: days_of_cover_norm   = clamp(total_stock / max(daily_usage, 0.1), 0, 14) / 14
# 3: menu_dependency_norm = clamp(menu_count, 0, 10) / 10
# 4: price_trend_norm     = clamp((last_price - avg_price)/max(avg_price, 1), -0.5, 0.5) + 0.5
N = 3600
stock_ratio = np.random.uniform(0.0, 3.0, N)
usage_pressure = np.random.uniform(0.0, 2.0, N)
days_of_cover = np.random.uniform(0.0, 14.0, N)
menu_dep = np.random.uniform(0.0, 10.0, N)
price_trend = np.random.uniform(-0.5, 0.5, N)

X = np.stack([
    stock_ratio / 3.0,
    usage_pressure / 2.0,
    days_of_cover / 14.0,
    menu_dep / 10.0,
    price_trend + 0.5
], axis=1).astype(np.float32)

# Domain-grounded risk score -> 3 classes:
# 0 = AMAN, 1 = PERLU_RESTOCK, 2 = KRITIS
risk_score = (
    (1.0 - np.clip(stock_ratio / 1.8, 0.0, 1.0)) * 0.45 +
    np.clip(usage_pressure / 1.2, 0.0, 1.0) * 0.25 +
    (1.0 - np.clip(days_of_cover / 7.0, 0.0, 1.0)) * 0.20 +
    (menu_dep / 10.0) * 0.07 +
    np.clip(price_trend, 0.0, 0.5) * 0.06
)

y = np.zeros(N, dtype=np.int32)
y[risk_score >= 0.42] = 1
y[(risk_score >= 0.65) | (stock_ratio <= 0.65) | (days_of_cover <= 1.5)] = 2

split = int(N * 0.85)
X_train, X_val = X[:split], X[split:]
y_train, y_val = y[:split], y[split:]

model = tf.keras.Sequential([
    tf.keras.layers.Input(shape=(5,), name="stock_features"),
    tf.keras.layers.Dense(20, activation="relu"),
    tf.keras.layers.Dense(12, activation="relu"),
    tf.keras.layers.Dense(3, activation="softmax", name="risk_probs")
])

model.compile(
    optimizer=tf.keras.optimizers.Adam(learning_rate=0.01),
    loss="sparse_categorical_crossentropy",
    metrics=["accuracy"]
)

model.fit(X_train, y_train, validation_data=(X_val, y_val), epochs=35, batch_size=64, verbose=0)
loss, acc = model.evaluate(X_val, y_val, verbose=0)
print(f"VAL_ACCURACY={acc:.4f}")

# Convert to pure built-in ops TFLite model (compatible with org.tensorflow:tensorflow-lite 2.16.1)
converter = tf.lite.TFLiteConverter.from_keras_model(model)
converter.optimizations = []
tflite_bytes = converter.convert()

out_dir = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "KyfeinAndroid", "app", "src", "main", "assets")
os.makedirs(out_dir, exist_ok=True)
out_path = os.path.join(out_dir, "kyfein_stock_risk_model.tflite")
with open(out_path, "wb") as f:
    f.write(tflite_bytes)

# Verify inference with TFLite Interpreter
interpreter = tf.lite.Interpreter(model_path=out_path)
interpreter.allocate_tensors()
in_det = interpreter.get_input_details()
out_det = interpreter.get_output_details()

tests = [
    ("KRITIS", np.array([[0.10, 0.85, 0.05, 0.80, 0.60]], dtype=np.float32)),
    ("WASPADA", np.array([[0.38, 0.35, 0.25, 0.50, 0.55]], dtype=np.float32)),
    ("AMAN", np.array([[0.90, 0.08, 0.90, 0.30, 0.50]], dtype=np.float32)),
]
for label, sample in tests:
    interpreter.set_tensor(in_det[0]["index"], sample)
    interpreter.invoke()
    probs = interpreter.get_tensor(out_det[0]["index"])[0]
    print(f"TEST {label}: pred={int(np.argmax(probs))} probs={[round(float(p), 3) for p in probs]}")

print(f"SAVED={out_path} SIZE={len(tflite_bytes)} bytes")
