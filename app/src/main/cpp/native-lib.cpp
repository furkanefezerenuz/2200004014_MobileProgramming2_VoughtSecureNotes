#include <jni.h>
#include <string>
#include <vector>
#include <fcntl.h>
#include <unistd.h>
#include <cerrno>
#include <cstring> // memset için

// --- YARDIMCI FONKSİYONLAR ---

// 1. Rastgele sayı üretici (Linux kernel /dev/urandom kullanır)
static bool fill_random(uint8_t* out, size_t len) {
    int fd = open("/dev/urandom", O_RDONLY);
    if (fd < 0) return false;

    size_t off = 0;
    while (off < len) {
        ssize_t n = read(fd, out + off, len - off);
        if (n < 0) {
            if (errno == EINTR) continue;
            close(fd);
            return false;
        }
        if (n == 0) { // Beklenmedik durum
            close(fd);
            return false;
        }
        off += static_cast<size_t>(n);
    }
    close(fd);
    return true;
}

// 2. Şifreleme/Çözme Mantığı (Custom XOR + Key Mixing Algoritması)
// Custom symmetric encryption: XOR with enhanced key scheduling
// This function is self-inverse (encrypt(encrypt(data)) = data)
void process_data(const uint8_t* input, size_t input_len,
                  const uint8_t* key, size_t key_len,
                  uint8_t* output) {
    for (size_t i = 0; i < input_len; ++i) {
        // Enhanced key scheduling: mix key bytes based on position
        uint8_t key_index = i % key_len;
        uint8_t key_byte = key[key_index];
        
        // Create derived key byte with position-dependent mixing
        uint8_t derived_key = key_byte;
        if (i > 0) {
            // Mix with previous key byte
            derived_key ^= key[(key_index + key_len - 1) % key_len];
            // Add position-based variation
            derived_key = (derived_key + static_cast<uint8_t>(i & 0xFF)) ^ 
                          static_cast<uint8_t>((i >> 8) & 0xFF);
        }
        
        // XOR with derived key (symmetric operation)
        output[i] = input[i] ^ derived_key;
    }
}

// --- JNI FONKSİYONLARI (Kotlin'in çağırdığı yerler) ---

extern "C" {

// 1. MASTER KEY ÜRETME FONKSİYONU
JNIEXPORT jbyteArray JNICALL
Java_com_example_voughtsecurenotes_crypto_NativeCrypto_generateMasterKey(JNIEnv *env, jobject thiz) {
    uint8_t key[32]; // 256-bit key

    if (!fill_random(key, sizeof(key))) {
        return nullptr; // Hata durumunda null dön
    }

    jbyteArray arr = env->NewByteArray(32);
    env->SetByteArrayRegion(arr, 0, 32, reinterpret_cast<jbyte*>(key));

    // Güvenlik için belleği temizle
    std::memset(key, 0, sizeof(key));
    return arr;
}

// 2. ŞİFRELEME (ENCRYPT) FONKSİYONU
JNIEXPORT jbyteArray JNICALL
Java_com_example_voughtsecurenotes_crypto_NativeCrypto_encrypt(JNIEnv *env, jobject thiz,
                                                               jstring plain_text,
                                                               jbyteArray key) {
    // Kotlin String'i C string'e çevir
    const char *nativeString = env->GetStringUTFChars(plain_text, 0);
    size_t stringLength = env->GetStringUTFLength(plain_text);

    // Key'i al
    jbyte *nativeKey = env->GetByteArrayElements(key, NULL);
    jsize keyLength = env->GetArrayLength(key);

    // Çıktı için yer ayır
    std::vector<uint8_t> buffer(stringLength);

    // İşlemi yap
    process_data((uint8_t*)nativeString, stringLength,
                 (uint8_t*)nativeKey, keyLength,
                 buffer.data());

    // Temizlik
    env->ReleaseStringUTFChars(plain_text, nativeString);
    env->ReleaseByteArrayElements(key, nativeKey, JNI_ABORT);

    // Sonucu Kotlin ByteArray olarak hazırla
    jbyteArray output = env->NewByteArray(stringLength);
    env->SetByteArrayRegion(output, 0, stringLength, (jbyte*)buffer.data());

    return output;
}

// 3. ŞİFRE ÇÖZME (DECRYPT) FONKSİYONU
JNIEXPORT jstring JNICALL
Java_com_example_voughtsecurenotes_crypto_NativeCrypto_decrypt(JNIEnv *env, jobject thiz,
                                                               jbyteArray cipher_data,
                                                               jbyteArray key) {
    // Şifreli veriyi al
    jbyte *nativeCipher = env->GetByteArrayElements(cipher_data, NULL);
    jsize cipherLength = env->GetArrayLength(cipher_data);

    // Key'i al
    jbyte *nativeKey = env->GetByteArrayElements(key, NULL);
    jsize keyLength = env->GetArrayLength(key);

    // Çıktı için yer ayır
    std::vector<uint8_t> buffer(cipherLength);

    // İşlemi yap (XOR'un tersi yine XOR'dur)
    process_data((uint8_t*)nativeCipher, cipherLength,
                 (uint8_t*)nativeKey, keyLength,
                 buffer.data());

    // String sonlandırıcı karakter ekle (C++ string mantığı için)
    buffer.push_back('\0');

    // Temizlik
    env->ReleaseByteArrayElements(cipher_data, nativeCipher, JNI_ABORT);
    env->ReleaseByteArrayElements(key, nativeKey, JNI_ABORT);

    // Sonucu Kotlin String olarak dön
    return env->NewStringUTF((char*)buffer.data());
}

} // extern "C" bitişi