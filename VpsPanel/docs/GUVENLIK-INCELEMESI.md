# VPS Panel 1.0 güvenlik incelemesi

**5 Aralık 2026 · Bulgular açık.** İlk düzeltme önceliği, kayıtlı parolanın yeni bir sunucuya taşınmasını ve anahtar parolasının SSH giriş parolası olarak kullanılmasını önlemektir. Ayrıca dağıtımdan önce Bouncy Castle sürümünü güncelleyin ve imzalı release paketini doğrulayın.

İncelenen debug APK’nın SHA-256 özeti `3ab69929bf38c4077cf7d231c5c4cd1a9983f647ef44058f23a2c1558c76b3f6`. Öncelikler erişim koşullarını ve VPS Panel’deki etkiyi dikkate alır.

## Kaynak koduyla doğrulanan bulgular

| Öncelik | Sorun, önkoşul ve etki | Düzeltme ve kabul ölçütü |
| --- | --- | --- |
| Yüksek | Profil düzenleyicisi giriş parolası ve özel anahtarın kilit parolası için aynı değeri korur. Kullanıcı mevcut özel anahtar metnini temizleyip maskeli parola alanını bırakırsa form kaydedilir. Sonraki bağlantıda SSH sunucusu, yerel anahtar kilit parolasını hesap parolası olarak alır. Ayrıca kullanıcı hedef adresi ve geçerli parmak izini başka bir sunucuya göre güncellediğinde eski hesap parolası yeni sunucuya gönderilebilir. Her iki durumda da SSH parmak izi denetimi çalışır. [Profil formu](../app/src/main/java/tr/vps/panel/MainActivity.kt#L266) · [Kimlik doğrulama seçimi](../app/src/main/java/tr/vps/panel/Core.kt#L129) | Giriş parolası ve anahtar kilit parolasını ayrı alanlarda ve ayrı kimlik türlerinde saklayın. Kimlik türü veya sunucu kimliği değişince yeni kimlik bilgisi isteyin. Testte hedef profil değiştirildiğinde eski sır ile hiçbir parola doğrulama girişimi yapılmamalı. |
| Orta | Bir SSH sunucusu sağlık komutunu hatayla bitirdiğinde birleşik çıktı istisna mesajı olur. Uygulama mesajı ölçüm geçmişine tam olarak yazar. Tek komutta 256 KiB sınırı olsa da son 60 hatada profil başına yaklaşık 15 MiB ham metin birikebilir. JSON, şifreleme ve tekrar serileştirme ek maliyet getirir. Denetlenen sunucunun bozulması veya ele geçirilmesi Android tarafında izlemeyi yavaşlatabilir. [Çıkış kodu](../app/src/main/java/tr/vps/panel/Core.kt#L167) · [Hata kaydı](../app/src/main/java/tr/vps/panel/Core.kt#L204) · [Geçmiş](../app/src/main/java/tr/vps/panel/Core.kt#L78) | Kalıcı hata kaydını kısa, yapılandırılmış bir kodla ve sınırlı tanı metniyle tutun. Kabul testinde art arda büyük hata yanıtları profil geçmişinin belirlenmiş bayt bütçesini aşmamalı. |
| Orta | Terminal girdi kuyruğu SSH bağlantısından uzun yaşar. Oturum kapalıyken veya yeniden bağlanma sırasında yazılan metin kuyrukta kalabilir. Yeni kabuk açılınca bu metin yeni oturuma gönderilir. Enter içeren önceki girdi, kullanıcının beklemediği bir kabuk bağlamında komut çalıştırabilir. [Kuyruk](../app/src/main/java/tr/vps/panel/Terminal.kt#L15) · [Yeniden bağlanma](../app/src/main/java/tr/vps/panel/Terminal.kt#L79) · [SSH’ye yazma](../app/src/main/java/tr/vps/panel/Terminal.kt#L101) | Kuyruğu etkin oturuma bağlayın, bağlantı kapanınca atın ve kabuk hazır olana dek girdi kabul etmeyin. Kapalı oturuma yazılan metin ikinci oturuma ulaşmamalı. |
| Düşük | Anahtar kurulumunda açık anahtar önce sunucuya eklenir. Yeni girişin doğrulanması veya yerel kaydın tamamlanması kesilirse sunucuda uygulamanın izleyemediği bir yetki kalır. Her yeniden deneme yeni bir anahtar üretir. Bu durum tek başına üçüncü kişiye özel anahtarı vermez, ancak yetki envanterini ve iptali zorlaştırır. [Sunucuda yetkilendirme](../app/src/main/java/tr/vps/panel/Detail.kt#L366) · [Profil kaydı](../app/src/main/java/tr/vps/panel/Detail.kt#L358) | Açık anahtarın parmak izini ve bekleyen işlemi önce güvenli biçimde kaydedin. Tekrar deneme aynı anahtarla devam etmeli veya yalnızca ilgili anahtarı geri alabilmeli. |
| Düşük | AI analiz isteği sürerken günlük alanı düzenlenebilir. Ekran eski öneriyi temizler, ancak bekleyen yanıt geldiğinde önceki metne ait öneri yeniden gösterilir. Operatör öneriyi yeni günlükle ilişkilendirip ilgisiz bir servisi yeniden başlatabilir. İzinli komut listesi ve kullanıcı onayı bu etkinin önkoşullarıdır. [Girdi ve istek](../app/src/main/java/tr/vps/panel/Detail.kt#L155) · [Onay](../app/src/main/java/tr/vps/panel/Detail.kt#L211) | Yanıtı kaynak metnin sürümüne bağlayın veya istek süresince düzenlemeyi kapatın. Değişmiş girdiye ait eski yanıt çalıştırılabilir bir öneri oluşturmamalı. |

## Bağımlılık duyuruları

Gradle’ın çevrimdışı çözdüğü `debugRuntimeClasspath` grafiğinden 108 farklı Maven paketinin seçilen sürümü çıkarıldı. Bu liste platform ve sürüm yönetimi modüllerini de içerir. Paket adları ve sürümler OSV ile sorgulandı. Yerel xterm.js dosyası, derlemede kullanılan `@xterm/xterm@5.5.0` paketiyle bayt düzeyinde karşılaştırıldı ve npm kaydı ayrıca sorgulandı.

Beş eşleşmenin tamamı **org.bouncycastle:bcprov-jdk18on:1.79** için döndü. Uygulama kodunda aşağıdaki işlevleri doğrudan çağıran bir yol saptanmadı. TLS sertifika kontrolü Android’in varsayılan TLS sağlayıcısını kullanıyor. JSch’nin, Java güvenlik sağlayıcılarının ve farklı anahtar biçimlerinin bütün dolaylı yolları doğrulanmadı. Bu nedenle beş duyuru, bileşen sürümüne ait açık bulgulardır. [Bağımlılık bildirimi](../app/build.gradle.kts#L28) · [TLS kontrolü](../app/src/main/java/tr/vps/panel/Core.kt#L212)

| Duyuru | Etkilenen işlem |
| --- | --- |
| [CVE-2025-14813](https://osv.dev/vulnerability/GHSA-574f-3g2m-x479) | GOST CTR şifrelemesinde sayaç ve anahtar akışı tekrarı |
| [CVE-2026-8763](https://osv.dev/vulnerability/GHSA-9pwp-9qqc-pr26) | Sertifika ad kısıtlarının doğrulanması |
| [CVE-2026-0636](https://osv.dev/vulnerability/GHSA-c3fc-8qff-9hwx) | LDAP sertifika deposu sorgularında girdi işleme |
| [CVE-2026-5598](https://osv.dev/vulnerability/GHSA-p93r-85wp-75v3) | FrodoKEM işleminde zamanlama yan kanalı |
| [CVE-2026-13506](https://osv.dev/vulnerability/GHSA-qp49-qgx5-5m26) | ASN.1 dizilerinin geç ayrıştırılmasında iç içe yapı sınırı |

**Kabul ölçütü.** Beş duyurunun tamamı için düzeltme içeren 1.85 veya daha yeni bir uyumlu sürüm seçin, çözümlenen sürümü yeniden sorgulayın. En düşük desteklenen Android sürümünde şifreli özel anahtar içe aktarma, anahtar üretme ve SSH oturumu testlerini çalıştırın.

## Dağıtım ve gizlilik

- **Debug APK.** Paket manifesti `application-debuggable` içeriyor. Yetkili bir Android hata ayıklama bağlantısına sahip kişi uygulama işlemindeki çözülmüş verilere erişebilir. Bu teslim test amaçlıdır. GitHub Releases için imzalanmış release APK’nın son manifestinde hata ayıklamanın kapalı olduğunu doğrulayın.
- **Günlüklerin aktarımı.** Gemini isteği, operatörün inceleyip gönderdiği metni olduğu gibi iletir. Parola, erişim belirteci veya müşteri bilgisi içeren günlükler için gönderim öncesi maskeleme eklenmesi veri ifşası riskini azaltır. [Gemini isteği](../app/src/main/java/tr/vps/panel/Doctor.kt#L24)
- **Derleme bütünlüğü.** Gradle dağıtımı HTTPS ile indiriliyor. Wrapper yapılandırmasında dağıtımın beklenen SHA-256 değeri bulunmuyor. İlk dağıtım öncesinde resmi özeti doğrulayıp sabitleyin. [Wrapper ayarları](../gradle/wrapper/gradle-wrapper.properties)
- **Bildirimler.** Sağlık bildirimleri sunucu adını ve uyarı metnini içerir. Kilit ekranındaki görünürlük Android ve kullanıcı ayarına bağlıdır. Hassas ortamlarda genel bir kilit ekranı metni kullanın. [Bildirim içeriği](../app/src/main/java/tr/vps/panel/HealthWorker.kt#L61)

## Kapsam ve sınırlar

SSH parmak izi denetimi, kimlik saklama, SSH komutlarının oluşturulması, yerel WebView ve JavaScript köprüsü, AI veri aktarımı ve onay akışı, arka plan işleri, TLS, uygulama manifesti ve debug paketinin birleşik manifesti incelendi. Kaynak dosyalarında yaygın PEM özel anahtar, Google API anahtarı ve GitHub belirteci kalıpları arandı. Bu kalıplarda eşleşme görülmedi. Kaynakta SSH parmak izi uyuşmazlığını kabul eden veya modelin serbest metnini doğrudan kabuğa gönderen bir yol bulunmadı.

Bu, yerel statik kod ve bağımlılık incelemesidir. Bu oturumda Codex Security yönetilen tarama hizmeti kullanılamadı. Canlı VPS, Gemini hesabı, dinamik saldırı testi, Android işletim sistemi ve WebView sağlayıcısının iç kodu, derleme eklentilerinin tüm geçişli bağımlılıkları ve imzalı release paketi kapsam dışındadır. İnceleme tarihi ve paket sürümleri değiştikçe duyuru sonuçları değişebilir.
