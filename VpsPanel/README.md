# VPS Panel

Android 9 ve üzeri için Türkçe SSH yönetim uygulaması. Kotlin, Jetpack Compose Material 3, JSch, WorkManager ve xterm.js kullanır. Sunucu profilleri, anahtarlar ve analiz geçmişi Android Keystore ile korunan şifreli tercihlerde saklanır.

## İlk bağlantı

1. **Sunucu ekle** ekranına Linux sunucusunun adresini, SSH portunu ve kullanıcı adını yazın. Parola veya özel anahtar kullanabilirsiniz.
2. VPS sağlayıcısının güvenilir konsolundan SSH sunucu anahtarının SHA-256 parmak izini alın. Örneğin ECDSA anahtarı için `ssh-keygen -lf /etc/ssh/ssh_host_ecdsa_key.pub -E sha256` çalıştırın. SSH görüşmesinde seçilen anahtarla aynı türün parmak izini girin. Uyuşmazlıkta uygulama kimlik bilgilerini göndermeden bağlantıyı keser.
3. HTTPS sertifikası izlenecekse alan adını girin. Acil durum panelinde kullanılacak systemd servislerini virgülle ayırın.
4. AI analizi için **Ayarlar** ekranından kendi Gemini API anahtarınızı ve hesabınızda etkin modeli girin. Ücretsiz kullanım sağlayıcı kotasına bağlıdır.

## İzleme ve yönetim

- Genel bakış açıkken yaklaşık 10 saniyede bir CPU, RAM, kök dosya sistemi ve swap ölçülür. Son 60 ölçüm cihazda tutulur.
- WorkManager bağlantı varken en az 15 dakika aralıkla kontrol yapar. Android güç yönetimi işi erteleyebilir. Erişim hatası, en az %90 kullanım veya sertifika bitimine en fazla 21 gün kalması bildirim oluşturur. Android 13 ve üzerinde ayarlardan bildirim izni verin.
- Terminal gerçek bir SSH PTY oturumu açar. Terminal sekmesinden çıkınca oturum kapanır.
- AI Doktor'da günlük kaynağını seçin, metni inceleyip gerekiyorsa hassas alanları silin, sonra Gemini'ye gönderin. Son 20 özet cihazda tutulur. Uygulanabilecek servis yeniden başlatma komutları uygulamada tanımlıdır. Komut ve hedef ikinci bir onayda gösterilir.
- Yönetim sekmesi Docker durumu ve logları, yeniden başlatma sayısı, erişim günlükleri, SSH giriş hataları, Fail2ban, sertifika süresi ve cron günlüklerini sunar. Trafik görünümü beş saniyede bir yenilenir.
- Yeni cihaz anahtarı oluşturulursa açık anahtar mevcut SSH hesabının authorized_keys dosyasına eklenir. Yeni anahtarla bağlantı doğrulanınca profil güncellenir.
- Yönetim komutları kayıtlı SSH hesabının yetkileriyle çalışır. İlgili Linux bileşeni, günlük veya yetki eksikse sunucunun hata çıktısı gösterilir.

## Derleme

JDK 17 ve Android SDK 35 ile proje kökünde `./gradlew assembleDebug` çalıştırın veya projeyi Android Studio ile açın. APK, `app/build/outputs/apk/debug/app-debug.apk` konumunda üretilir.

## Güvenlik ve sürüm durumu

1.0 bir test sürümüdür. Mevcut APK hata ayıklamaya açıktır. Üretim sunucularının kimlik bilgilerini kullanmadan önce aşağıdaki rapordaki parola ve anahtar yönetimi bulgularını değerlendirin. GitHub Releases’a dağıtım için ayrı bir release anahtarıyla imzalanmış, hata ayıklaması kapalı bir paket hazırlayın.

| Belge | İçerik |
| --- | --- |
| [Güvenlik incelemesi](docs/GUVENLIK-INCELEMESI.md) | 1.0 kaynak kodu, bağımlılık duyuruları, öncelikler ve düzeltme kabul ölçütleri |
| [Güvenlik bildirimi](SECURITY.md) | Bakım ekibine hassas bilgileri paylaşmadan özel bildirim gönderme |

**Veri akışı.** Sağlık ölçümleri, terminal ve yönetim işlemleri için telefon doğrudan seçili SSH sunucusuna bağlanır. TLS izlemesi tanımladığınız alan adına 443 numaralı porttan bağlanır. AI Doktor’da gönderimi seçerseniz ekrandaki günlük metni Google Gemini’ye gider. Bu sürüm metindeki sırları otomatik olarak maskelemez. API anahtarını, VPS parolasını ve özel SSH anahtarını kaynak dosyalarına eklemeyin.
