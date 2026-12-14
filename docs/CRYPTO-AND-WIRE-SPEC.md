# Lucent Cryptographic & Wire Format Specification

This document specifies the on-disk and wire binary formats used by Lucent for encrypted backups, attachments, cloud credential portability, and passphrase-bound key recovery.

---

## 1. Stream Cipher (`FileCrypto` — `LCNTCRY1`)

Used for at-rest attachments, harness encrypted vault entries, and as the inner payload cipher for encrypted `.lcb` backup streams.

| Field | Size (bytes) | Description |
|---|---|---|
| `MAGIC` | 8 | ASCII `LCNTCRY1` |
| `VERSION` | 1 | `0x01` |
| `NONCE_PREFIX` | 8 | Random per-stream prefix |
| `FRAMES...` | variable | Sequence of authenticated encrypted frames |

Each chunk `chunkIndex` (uint64 big-endian, starting at `0`) uses a 12-byte AES-256-GCM nonce derived from `NONCE_PREFIX || uint32_be(chunkIndex)` and is framed as:

- Frame type: `1 byte` (`0x00` = data chunk, `0x01` = EOF sentinel)
- Ciphertext length: `4 bytes` big-endian (`ciphertext_with_tag.size`)
- Payload: AES-256-GCM ciphertext + 16-byte authentication tag

### Associated Data (`streamAad`)

- Callers may bind an external byte string `streamAad` (empty `ByteArray(0)` by default).
- Per-frame AAD for chunk `i` incorporates `streamAad`, frame type, chunk index, and total frame metadata so frame reordering, truncation, or external header tampering fails tag verification.

---

## 2. Encrypted Backup Envelope (`BackupCrypto` — `LCNTBAK1`)

### Versions

| Version | Value | Description |
|---|---|---|
| Legacy v1 | `0x01` | Single-key fixed header (`MAGIC || version || mode || iterations(4B BE) || salt(16B)`), empty `streamAad`. |
| Legacy v2 | `0x02` | Single-key header + optional length-prefixed JSON recovery envelope, empty `streamAad`. |
| Legacy v3 | `0x03` | Multi-password DEK key-wrapping slots + optional recovery envelope, unauthenticated header. |
| Current v4 | `0x04` | Authenticated header (`VERSION_AUTH_HEADER`): full serialized header bytes (`headerBytes`) passed as `streamAad` to `FileCrypto`; DEK wrapping slots also bind slot AAD `"lucent-backup-slot-v4"`. |

### Version 4 Layout

```
[0..8)    MAGIC = "LCNTBAK1"
[8]       version = 0x04
[9]       mode (0 = APP_KEY, 1 = PASSWORD)
[10]      headerKind (0 = HEADER_KIND_SINGLE, 1 = HEADER_KIND_SLOTS)
```

#### Case A: `HEADER_KIND_SINGLE (0x00)`
```
iterations   4B BE (PASSWORD: 210,000, APP_KEY: 10,000)
salt         16B PBKDF2-HMAC-SHA256 salt
recoveryLen  4B BE
recoveryJson UTF-8 recovery JSON envelope (or empty)
```
Followed directly by the `LCNTCRY1` `FileCrypto` stream keyed with `PBKDF2-HMAC-SHA256(secret, salt, iterations, 256)` and `streamAad = full_header_bytes`.

#### Case B: `HEADER_KIND_SLOTS (0x01)`
A random 256-bit Data Encryption Key (DEK) encrypts the `LCNTCRY1` payload stream (`streamAad = full_header_bytes`). The header stores 1..3 wrapped key slots:

```
slotCount     1B count of password slots (1..3)
For each slot:
  salt        16B PBKDF2 salt
  iterations  4B BE (210,000)
  iv          12B AES-GCM IV
  wrappedLen  4B BE
  wrappedDek  AES-256-GCM(PBKDF2(password, salt, iterations), iv, DEK, aad="lucent-backup-slot-v4")
recoveryLen   4B BE
recoveryJson  UTF-8 recovery JSON envelope (optionally carrying a security-answer-wrapped DEK)
```

---

## 3. Framed Backup Stream (`BackupFrames` — `0x4C 0x01`)

Inside the decrypted `.lcb` payload stream:

| Offset | Size | Value |
|---|---|---|
| `[0]` | 1B | `FRAME_MAGIC = 0x4C` (`'L'`) |
| `[1]` | 1B | `FRAME_VERSION = 0x01` |

Followed by frames until EOF:
- Header frame / JSON manifest frame + binary blob frames (`[nameLen][nameUtf8][blobSize][blobBytes...]`).
- Blob routing prefixes:
  - `harness:<relPath>` — Harness home files (todos, memory, skills, audit logs)
  - `att:<uuid>` — Individually encrypted/raw attachment streams streamed directly through `AttachmentStore.openSource` (not inlined as Base64 inside manifest JSON during encrypted `.lcb` exports)
  - Local model slots / mmproj blobs

Restore reads and writes `att:<uuid>` frames to `AttachmentStore` before importing database rows so every note/task/chat reference resolves immediately on commit.

---

## 4. Passphrase-Bound User Key Recovery (`UserKeyRecovery` — `u1:`)

Hardware/OS keystores (`AndroidKeyStore`, Windows DPAPI, Linux `SecretService`) can become unavailable after credential changes or OS keystore resets. When App Lock is enabled with a passphrase, Lucent wraps the 32-byte `data.key` and `att.key` secrets into companion `.recovery` files:

- Prefix: `"u1:"`
- Payload: Base64(`salt[16] || iv[12] || aesGcmCiphertext`)
- KDF: `PBKDF2-HMAC-SHA256(passphrase, salt, 210_000, 256 bits)`
- Cipher: AES-256-GCM with fixed AAD `"lucent-user-key-recovery-v1"`

Clearing or disabling App Lock removes `.recovery` envelopes cleanly.

---

## 5. Cloud Sync Password Portability (`CloudPasswordCodec` — `p1:`)

- **At rest**: Encrypted using `LocalSecrets` (`enc:...` bound to the local device keystore/DPAPI).
- **Inside `.lcb` backups**: `encodeForBackup` unwraps local device encryption and wraps using `p1:` portable AES-GCM encryption backed by the backup's authenticated archive container so restoring to a new phone or PC preserves cloud sync credentials without binding to the old device's hardware keystore.
- **On restore**: `decodeFromBackup` validates `p1:` and re-encrypts with the destination device's `LocalSecrets`.
