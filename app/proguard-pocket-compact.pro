# Compact delivery build: only remove unreachable code. Do not rename wire-bound classes
# or run aggressive optimizations; retain consumer rules from Compose, Hilt and networking.
-dontobfuscate
-dontoptimize

# EdDSA-Java includes a desktop fallback for the JDK's internal X509Key. Android's
# manifest verifier constructs an EdDSAPublicKey directly and never takes that fallback.
-dontwarn sun.security.x509.X509Key
