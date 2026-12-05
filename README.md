# VDS panel yonetim uygulaması
Yapay zeka entegreli sunucu yönetim uygulaması 
VPS Panel, Linux sunucularını Android telefon üzerinden izlemek ve yönetmek için geliştirilmiş Türkçe bir uygulamadır. Telefon, SSH üzerinden doğrudan sunucuya bağlanır. Böylece ayrı bir yönetim sunucusu kurmaya gerek kalmaz. Ana ekranda birden fazla VPS’in bağlantı durumu, CPU ve RAM kullanımı görülebilir. Her sunucunun ayrıntı ekranında disk ve swap kullanımı da grafiklerle takip edilebilir.

Uygulamanın AI Doktor özelliği, sunucu günlüklerini anlamlandırmaya yardımcı olur. Kullanıcı incelemek istediği günlüğü seçer, hassas bilgileri temizleyebilir ve metni Gemini’ye gönderir. AI Doktor, sorunun olası nedenini Türkçe açıklar. Örneğin Nginx’in yeniden başlatılması önerilirse kullanıcı hedef sunucuyu ve çalışacak komutu görür. İşlem ancak onay verdiğinde uygulanır.

VPS Panel ayrıca etkileşimli bir SSH terminali, Docker konteyner yönetimi, Nginx ve Apache erişim günlükleri, Fail2ban ve cron denetimi sunar. Arka plan kontrolleri, kaynak kullanımı yükseldiğinde, SSH bağlantısı başarısız olduğunda veya TLS sertifikasının bitişi yaklaştığında bildirim verebilir.

Kotlin ve Jetpack Compose ile geliştirilen uygulama Android 9 ve üzerini destekler. Mevcut 1.0 test sürümünün bilinen güvenlik bulguları proje raporunda belgelenmiştir.w
