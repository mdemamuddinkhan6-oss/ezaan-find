#!/usr/bin/env python3
"""Rebuild the SAME signing key on every CI run from DEBUG_SIGNING_SEED.
The seed lives only in the GitHub Actions secret. Never commit it and never
delete/change the secret, or update installs will hit a signature conflict.
Deterministic RSA prime search (seeded PRNG) + fixed certificate fields +
RSA PKCS1v15 (deterministic) => identical certificate every build.
"""
import datetime, hashlib, math, os, random, sys
from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.hazmat.primitives.serialization import pkcs12
from cryptography.x509.oid import NameOID

seed = os.environ.get("DEBUG_SIGNING_SEED", "")
if len(seed) < 16:
    sys.exit("DEBUG_SIGNING_SEED missing/too short; refusing random key")
rng = random.Random(hashlib.sha256(seed.encode()).digest())
SMALL = [2,3,5,7,11,13,17,19,23,29,31,37,41,43,47,53,59,61,67,71,73,79,83,89,97,101,103,107,109,113,127,131,137,139,149,151,157,163,167,173,179,181,191,193,197,199,211,223,227,229,233,239,241,251,257,263,269,271,277,281,283,293,307,311,313,317,331,337,347,349,353,359,367,373,379,383,389,397,401,409,419,421,431,433,439,443,449,457,461,463,467,479,487,491,499,503,509,521,523,541,547,557,563,569,571,577,587,593,599,601,607,613,617,619,631,641,643,647,653,659,661,673,677,683,691,701,709,719,727,733,739,743,751,757,761,769,773,787,797,809,811,821,823,827,829,839,853,857,859,863,877,881,883,887,907,911,919,929,937,941,947,953,967,971,977,983,991,997]

def is_prime(n):
    for p in SMALL:
        if n % p == 0:
            return n == p
    d, r = n - 1, 0
    while d % 2 == 0:
        d //= 2; r += 1
    for a in SMALL[:16]:
        x = pow(a, d, n)
        if x in (1, n - 1):
            continue
        for _ in range(r - 1):
            x = (x * x) % n
            if x == n - 1:
                break
        else:
            return False
    return True

def gen_prime():
    while True:
        c = rng.getrandbits(1024) | (1 << 1023) | (1 << 1022) | 1
        if math.gcd(c - 1, 65537) != 1:
            continue
        if is_prime(c):
            return c

p, q = gen_prime(), gen_prime()
while q == p:
    q = gen_prime()
if p < q:
    p, q = q, p
e = 65537
n = p * q
phi = (p - 1) * (q - 1)
d = pow(e, -1, phi)
key = rsa.RSAPrivateNumbers(p % (q - 1) if False else d % (p - 1), d % (q - 1), pow(q, -1, p), p, q, d, rsa.RSAPublicNumbers(e, n)).private_key()
name = x509.Name([x509.NameAttribute(NameOID.COUNTRY_NAME, "US"), x509.NameAttribute(NameOID.ORGANIZATION_NAME, "Android"), x509.NameAttribute(NameOID.COMMON_NAME, "Android Debug")])
cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name)
    .public_key(key.public_key()).serial_number(1)
    .not_valid_before(datetime.datetime(2020, 1, 1, tzinfo=datetime.timezone.utc))
    .not_valid_after(datetime.datetime(2050, 1, 1, tzinfo=datetime.timezone.utc))
    .sign(key, hashes.SHA256()))
data = pkcs12.serialize_key_and_certificate(b"androiddebugkey", key, cert, None, serialization.BestAvailableEncryption(b"android"))
with open("debug.keystore", "wb") as f:
    f.write(data)
print("Stable signing key written. Cert SHA-256:", cert.fingerprint(hashes.SHA256()).hex())
print("Cert SHA-1:", cert.fingerprint(hashes.SHA1()).hex())
