# MTG Voucher v3 — RouterOS API

هذه النسخة لا تستخدم REST نهائياً.
تتصل مباشرة بخدمة RouterOS API على المنفذ 8728، ثم تستخدم أوامر User Manager الرسمية:
- /user-manager/profile/print
- /user-manager/user/add
- /user-manager/user-profile/add

قبل التشغيل:
WinBox > IP > Services > api
خليها Enabled على port 8728، ويفضل تقييد Available From لشبكتك المحلية.

GitHub:
Actions > Build + Verify MTG Voucher v3 > Run workflow
ثم نزّل Artifact: MTG-Voucher-v3-VERIFIED
