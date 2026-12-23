# Bitwarden sample exports (test data)

Copied unchanged from KeePassXC (https://github.com/keepassxreboot/keepassxc, commit
`2413eacab4915fedc98ea90e58400374bcb70429`, `tests/data/`; GPL-2.0-or-later / GPL-3.0, see its COPYING), where
`tests/TestImports.cpp` uses them for its Bitwarden reader. Both encrypted exports open with the password `a`.

| file | sha256 | what |
|---|---|---|
| bitwarden_export.json | c5992873b5e30bd06417a81138600242bf7c92221cbe3ba4e7e456ebcde86d03 | plain: a login, a secure note, a card, an identity |
| bitwarden_encrypted_export.json | 20ce61501ec461dbcb4a92c927de86084fb987af033355f57b166ec0d0ca054f | password protected, PBKDF2 100 000 |
| bitwarden_encrypted_argon2id_export.json | b5efdfc300dea061aaed6f76c882a0e0b9b86126db59f92e621f9c723d643c4a | password protected, Argon2id t=3 m=64 MiB p=4 |
| bitwarden_passkey_export.json | e935950d4b294339d3661d8350b7d2f9ec1223ea42d044761b23b76a519f0eac | a webauthn.io login with an ES256 passkey |
