//! Pure-Rust, zero-dependency RFC 8032 Ed25519 signature verification and FIPS 180-4 SHA-512.
//!
//! Designed for verifying signed GlassDesign runtime resource bundles across all platforms
//! (Windows/WASM, macOS, Android) without pulling external cryptographic crates into `glass-core`.

/* ==========================================================================
   FIPS 180-4 SHA-512
   ========================================================================== */

const SHA512_K: [u64; 80] = [
    0x428a2f98d728ae22, 0x7137449123ef65cd, 0xb5c0fbcfec4d3b2f, 0xe9b5dba58189dbbc,
    0x3956c25bf348b538, 0x59f111f1b605d019, 0x923f82a4af194f9b, 0xab1c5ed5da6d8118,
    0xd807aa98a3030242, 0x12835b0145706fbe, 0x243185be4ee4b28c, 0x550c7dc3d5ffb4e2,
    0x72be5d74f27b896f, 0x80deb1fe3b1696b1, 0x9bdc06a725c71235, 0xc19bf174cf692694,
    0xe49b69c19ef14ad2, 0xefbe4786384f25e3, 0x0fc19dc68b8cd5b5, 0x240ca1cc77ac9c65,
    0x2de92c6f592b0275, 0x4a7484aa6ea6e483, 0x5cb0a9dcbd41fbd4, 0x76f988da831153b5,
    0x983e5152ee66dfab, 0xa831c66d2db43210, 0xb00327c898fb213f, 0xbf597fc7beef0ee4,
    0xc6e00bf33da88fc2, 0xd5a79147930aa725, 0x06ca6351e003826f, 0x142929670a0e6e70,
    0x27b70a8546d22ffc, 0x2e1b21385c26c926, 0x4d2c6dfc5ac42aed, 0x53380d139d95b3df,
    0x650a73548baf63de, 0x766a0abb3c77b2a8, 0x81c2c92e47edaee6, 0x92722c851482353b,
    0xa2bfe8a14cf10364, 0xa81a664bbc423001, 0xc24b8b70d0f89791, 0xc76c51a30654be30,
    0xd192e819d6ef5218, 0xd69906245565a910, 0xf40e35855771202a, 0x106aa07032bbd1b8,
    0x19a4c116b8d2d0c8, 0x1e376c085141ab53, 0x2748774cdf8eeb99, 0x34b0bcb5e19b48a8,
    0x391c0cb3c5c95a63, 0x4ed8aa4ae3418acb, 0x5b9cca4f7763e373, 0x682e6ff3d6b2b8a3,
    0x748f82ee5defb2fc, 0x78a5636f43172f60, 0x84c87814a1f0ab72, 0x8cc702081a6439ec,
    0x90befffa23631e28, 0xa4506cebde82bde9, 0xbef9a3f7b2c67915, 0xc67178f2e372532b,
    0xca273eceea26619c, 0xd186b8c721c0c207, 0xeada7dd6cde0eb1e, 0xf57d4f7fee6ed178,
    0x06f067aa72176fba, 0x0a637dc5a2c898a6, 0x113f9804bef90dae, 0x1b710b35131c471b,
    0x28db77f523047d84, 0x32caab7b40c72493, 0x3c9ebe0a15c9bebc, 0x431d67c49c100d4c,
    0x4cc5d4becb3e42b6, 0x597f299cfc657e2a, 0x5fcb6fab3ad6faec, 0x6c44198c4a475817,
];

/// Computes raw 64-byte FIPS 180-4 SHA-512 digest.
pub fn sha512_bytes(chunks: &[&[u8]]) -> [u8; 64] {
    let mut h: [u64; 8] = [
        0x6a09e667f3bcc908,
        0xbb67ae8584caa73b,
        0x3c6ef372fe94f82b,
        0xa54ff53a5f1d36f1,
        0x510e527fade682d1,
        0x9b05688c2b3e6c1f,
        0x1f83d9abfb41bd6b,
        0x5be0cd19137e2179,
    ];

    let total_len: usize = chunks.iter().map(|c| c.len()).sum();
    let bit_len = (total_len as u128).wrapping_mul(8);
    let mut padded = Vec::with_capacity(((total_len + 17 + 127) / 128) * 128);
    for c in chunks {
        padded.extend_from_slice(c);
    }
    padded.push(0x80);
    while (padded.len() % 128) != 112 {
        padded.push(0);
    }
    padded.extend_from_slice(&bit_len.to_be_bytes());

    for block in padded.chunks_exact(128) {
        let mut w = [0u64; 80];
        for i in 0..16 {
            w[i] = u64::from_be_bytes([
                block[i * 8],
                block[i * 8 + 1],
                block[i * 8 + 2],
                block[i * 8 + 3],
                block[i * 8 + 4],
                block[i * 8 + 5],
                block[i * 8 + 6],
                block[i * 8 + 7],
            ]);
        }
        for i in 16..80 {
            let s0 = w[i - 15].rotate_right(1) ^ w[i - 15].rotate_right(8) ^ (w[i - 15] >> 7);
            let s1 = w[i - 2].rotate_right(19) ^ w[i - 2].rotate_right(61) ^ (w[i - 2] >> 6);
            w[i] = w[i - 16]
                .wrapping_add(s0)
                .wrapping_add(w[i - 7])
                .wrapping_add(s1);
        }

        let [mut a, mut b, mut c, mut d, mut e, mut f, mut g, mut hh] = h;
        for i in 0..80 {
            let s1 = e.rotate_right(14) ^ e.rotate_right(18) ^ e.rotate_right(41);
            let ch = (e & f) ^ ((!e) & g);
            let temp1 = hh
                .wrapping_add(s1)
                .wrapping_add(ch)
                .wrapping_add(SHA512_K[i])
                .wrapping_add(w[i]);
            let s0 = a.rotate_right(28) ^ a.rotate_right(34) ^ a.rotate_right(39);
            let maj = (a & b) ^ (a & c) ^ (b & c);
            let temp2 = s0.wrapping_add(maj);

            hh = g;
            g = f;
            f = e;
            e = d.wrapping_add(temp1);
            d = c;
            c = b;
            b = a;
            a = temp1.wrapping_add(temp2);
        }

        h[0] = h[0].wrapping_add(a);
        h[1] = h[1].wrapping_add(b);
        h[2] = h[2].wrapping_add(c);
        h[3] = h[3].wrapping_add(d);
        h[4] = h[4].wrapping_add(e);
        h[5] = h[5].wrapping_add(f);
        h[6] = h[6].wrapping_add(g);
        h[7] = h[7].wrapping_add(hh);
    }

    let mut out = [0u8; 64];
    for (i, word) in h.iter().enumerate() {
        out[i * 8..(i + 1) * 8].copy_from_slice(&word.to_be_bytes());
    }
    out
}

/* ==========================================================================
   GF(2^255 - 19) Field Arithmetic (5 limbs x 51 bits)
   ========================================================================== */

const MASK51: u64 = (1u64 << 51) - 1;

#[derive(Clone, Copy, Debug)]
struct Fe([u64; 5]);

impl Fe {
    const ZERO: Fe = Fe([0, 0, 0, 0, 0]);
    const ONE: Fe = Fe([1, 0, 0, 0, 0]);

    /// Curve constant d = -121665 / 121666 mod p
    const D: Fe = Fe([
        0x00034dca135978a3,
        0x0001a8283b156ebd,
        0x0005e7a26001c029,
        0x000739c663a03cbb,
        0x00052036cee2b6ff,
    ]);

    /// 2 * d mod p
    const D2: Fe = Fe([
        0x00069b9426b2f159,
        0x00035050762add7a,
        0x0003cf44c0038052,
        0x0006738cc7407977,
        0x0002406d9dc56dff,
    ]);

    /// sqrt(-1) = 2^((p-1)/4) mod p
    const SQRT_M1: Fe = Fe([
        0x00061b274a0ea0b0,
        0x0000d5a5fc8f189d,
        0x0007ef5e9cbd0c60,
        0x00078595a6804c9e,
        0x0002b8324804fc1d,
    ]);

    fn from_bytes(b: &[u8; 32]) -> Fe {
        let load = |off: usize| -> u64 {
            u64::from_le_bytes([
                b[off],
                b[off + 1],
                b[off + 2],
                b[off + 3],
                b[off + 4],
                b[off + 5],
                b[off + 6],
                b[off + 7],
            ])
        };
        let t0 = load(0);
        let t1 = load(6) >> 3;
        let t2 = load(12) >> 6;
        let t3 = load(19) >> 1;
        let t4 = load(24) >> 12;
        Fe([
            t0 & MASK51,
            t1 & MASK51,
            t2 & MASK51,
            t3 & MASK51,
            t4 & MASK51,
        ])
    }

    fn reduce(&mut self) {
        let mut c;
        c = self.0[0] >> 51;
        self.0[0] &= MASK51;
        self.0[1] += c;
        c = self.0[1] >> 51;
        self.0[1] &= MASK51;
        self.0[2] += c;
        c = self.0[2] >> 51;
        self.0[2] &= MASK51;
        self.0[3] += c;
        c = self.0[3] >> 51;
        self.0[3] &= MASK51;
        self.0[4] += c;
        c = self.0[4] >> 51;
        self.0[4] &= MASK51;
        self.0[0] += c * 19;
    }

    fn to_bytes(mut self) -> [u8; 32] {
        self.reduce();
        self.reduce();
        // Final canonical reduction mod p = 2^255 - 19
        let mut q = (self.0[0] + 19) >> 51;
        q = (self.0[1] + q) >> 51;
        q = (self.0[2] + q) >> 51;
        q = (self.0[3] + q) >> 51;
        q = (self.0[4] + q) >> 51;

        self.0[0] += 19 * q;
        let mut c = self.0[0] >> 51;
        self.0[0] &= MASK51;
        self.0[1] += c;
        c = self.0[1] >> 51;
        self.0[1] &= MASK51;
        self.0[2] += c;
        c = self.0[2] >> 51;
        self.0[2] &= MASK51;
        self.0[3] += c;
        c = self.0[3] >> 51;
        self.0[3] &= MASK51;
        self.0[4] += c;
        self.0[4] &= MASK51;

        let mut out = [0u8; 32];
        let l0 = self.0[0] | (self.0[1] << 51);
        let l1 = (self.0[1] >> 13) | (self.0[2] << 38);
        let l2 = (self.0[2] >> 26) | (self.0[3] << 25);
        let l3 = (self.0[3] >> 39) | (self.0[4] << 12);
        out[0..8].copy_from_slice(&l0.to_le_bytes());
        out[8..16].copy_from_slice(&l1.to_le_bytes());
        out[16..24].copy_from_slice(&l2.to_le_bytes());
        out[24..32].copy_from_slice(&l3.to_le_bytes());
        out
    }

    fn add(self, rhs: Fe) -> Fe {
        let mut r = Fe([
            self.0[0] + rhs.0[0],
            self.0[1] + rhs.0[1],
            self.0[2] + rhs.0[2],
            self.0[3] + rhs.0[3],
            self.0[4] + rhs.0[4],
        ]);
        r.reduce();
        r
    }

    fn sub(self, rhs: Fe) -> Fe {
        // Add 2*p to avoid underflow
        let p0 = 0x000fffffffffffda_u64;
        let p1 = 0x000ffffffffffffe_u64;
        let mut r = Fe([
            self.0[0] + p0 - rhs.0[0],
            self.0[1] + p1 - rhs.0[1],
            self.0[2] + p1 - rhs.0[2],
            self.0[3] + p1 - rhs.0[3],
            self.0[4] + p1 - rhs.0[4],
        ]);
        r.reduce();
        r
    }

    fn neg(self) -> Fe {
        Fe::ZERO.sub(self)
    }

    fn mul(self, rhs: Fe) -> Fe {
        let a = self.0;
        let b = rhs.0;
        let b1_19 = (b[1] as u128) * 19;
        let b2_19 = (b[2] as u128) * 19;
        let b3_19 = (b[3] as u128) * 19;
        let b4_19 = (b[4] as u128) * 19;

        let a0 = a[0] as u128;
        let a1 = a[1] as u128;
        let a2 = a[2] as u128;
        let a3 = a[3] as u128;
        let a4 = a[4] as u128;

        let b0 = b[0] as u128;
        let b1 = b[1] as u128;
        let b2 = b[2] as u128;
        let b3 = b[3] as u128;
        let b4 = b[4] as u128;

        let mut t0 = a0 * b0 + a1 * b4_19 + a2 * b3_19 + a3 * b2_19 + a4 * b1_19;
        let mut t1 = a0 * b1 + a1 * b0 + a2 * b4_19 + a3 * b3_19 + a4 * b2_19;
        let mut t2 = a0 * b2 + a1 * b1 + a2 * b0 + a3 * b4_19 + a4 * b3_19;
        let mut t3 = a0 * b3 + a1 * b2 + a2 * b1 + a3 * b0 + a4 * b4_19;
        let mut t4 = a0 * b4 + a1 * b3 + a2 * b2 + a3 * b1 + a4 * b0;

        let m = MASK51 as u128;
        t1 += t0 >> 51;
        t0 &= m;
        t2 += t1 >> 51;
        t1 &= m;
        t3 += t2 >> 51;
        t2 &= m;
        t4 += t3 >> 51;
        t3 &= m;
        t0 += (t4 >> 51) * 19;
        t4 &= m;
        t1 += t0 >> 51;
        t0 &= m;

        Fe([t0 as u64, t1 as u64, t2 as u64, t3 as u64, t4 as u64])
    }

    fn sq(self) -> Fe {
        self.mul(self)
    }

    /// Computes self^(2^252 - 3) mod p for square root & inversion.
    fn pow22523(self) -> Fe {
        let mut t0 = self.sq();
        let mut t1 = t0.sq().sq();
        t1 = self.mul(t1);
        t0 = t0.mul(t1);
        t0 = t0.sq();
        t0 = t1.mul(t0);
        t1 = t0.sq();
        for _ in 1..5 {
            t1 = t1.sq();
        }
        t0 = t1.mul(t0);
        t1 = t0.sq();
        for _ in 1..10 {
            t1 = t1.sq();
        }
        t1 = t1.mul(t0);
        let mut t2 = t1.sq();
        for _ in 1..20 {
            t2 = t2.sq();
        }
        t1 = t2.mul(t1);
        t1 = t1.sq();
        for _ in 1..10 {
            t1 = t1.sq();
        }
        t0 = t1.mul(t0);
        t1 = t0.sq();
        for _ in 1..50 {
            t1 = t1.sq();
        }
        t1 = t1.mul(t0);
        t2 = t1.sq();
        for _ in 1..100 {
            t2 = t2.sq();
        }
        t1 = t2.mul(t1);
        t1 = t1.sq();
        for _ in 1..50 {
            t1 = t1.sq();
        }
        t0 = t1.mul(t0);
        t0 = t0.sq();
        t0 = t0.sq();
        self.mul(t0)
    }

    fn is_zero(self) -> bool {
        let b = self.to_bytes();
        let mut acc = 0u8;
        for byte in b {
            acc |= byte;
        }
        acc == 0
    }

    fn is_negative(self) -> bool {
        (self.to_bytes()[0] & 1) == 1
    }
}

/* ==========================================================================
   Extended Twisted Edwards Point (X : Y : Z : T), x = X/Z, y = Y/Z, xy = T/Z
   ========================================================================== */

#[derive(Clone, Copy)]
struct Point {
    x: Fe,
    y: Fe,
    z: Fe,
    t: Fe,
}

impl Point {
    const IDENTITY: Point = Point {
        x: Fe::ZERO,
        y: Fe::ONE,
        z: Fe::ONE,
        t: Fe::ZERO,
    };

    /// Standard Ed25519 base point B.
    fn basepoint() -> Point {
        // B_y = 4/5 mod p, encoded in RFC 8032 §5.1
        const B_BYTES: [u8; 32] = [
            0x58, 0x66, 0x66, 0x66, 0x66, 0x66, 0x66, 0x66,
            0x66, 0x66, 0x66, 0x66, 0x66, 0x66, 0x66, 0x66,
            0x66, 0x66, 0x66, 0x66, 0x66, 0x66, 0x66, 0x66,
            0x66, 0x66, 0x66, 0x66, 0x66, 0x66, 0x66, 0x66,
        ];
        Point::decompress(&B_BYTES).expect("Ed25519 basepoint must decompress")
    }

    fn decompress(bytes: &[u8; 32]) -> Option<Point> {
        let sign = (bytes[31] >> 7) == 1;
        let mut y_bytes = *bytes;
        y_bytes[31] &= 0x7f;

        // Enforce canonical encoding: y < p = 2^255 - 19
        let y = Fe::from_bytes(&y_bytes);
        if y.to_bytes() != y_bytes {
            return None;
        }

        let y2 = y.sq();
        let u = y2.sub(Fe::ONE); // y^2 - 1
        let v = y2.mul(Fe::D).add(Fe::ONE); // d*y^2 + 1
        let v3 = v.sq().mul(v);
        let v7 = v3.sq().mul(v);
        let mut x = u.mul(v3).mul(u.mul(v7).pow22523()); // (u * v^3) * (u * v^7)^((p-5)/8)

        let vx2 = v.mul(x.sq());
        if !vx2.sub(u).is_zero() {
            if vx2.add(u).is_zero() {
                x = x.mul(Fe::SQRT_M1);
            } else {
                return None;
            }
        }
        // RFC 8032 §5.1.3: if x == 0 and sign == 1, decoding fails
        if x.is_zero() && sign {
            return None;
        }
        if x.is_negative() != sign {
            x = x.neg();
        }
        let t = x.mul(y);
        Some(Point { x, y, z: Fe::ONE, t })
    }

    fn neg(self) -> Point {
        Point {
            x: self.x.neg(),
            y: self.y,
            z: self.z,
            t: self.t.neg(),
        }
    }

    fn add(self, q: Point) -> Point {
        let a = self.y.sub(self.x).mul(q.y.sub(q.x));
        let b = self.y.add(self.x).mul(q.y.add(q.x));
        let c = self.t.mul(Fe::D2).mul(q.t);
        let d = self.z.add(self.z).mul(q.z);
        let e = b.sub(a);
        let f = d.sub(c);
        let g = d.add(c);
        let h = b.add(a);
        Point {
            x: e.mul(f),
            y: g.mul(h),
            z: f.mul(g),
            t: e.mul(h),
        }
    }

    fn double(self) -> Point {
        let a = self.x.sq();
        let b = self.y.sq();
        let c = self.z.sq();
        let c = c.add(c);
        let h = a.add(b);
        let e = h.sub(self.x.add(self.y).sq());
        let g = a.sub(b);
        let f = c.add(g);
        Point {
            x: e.mul(f),
            y: g.mul(h),
            z: f.mul(g),
            t: e.mul(h),
        }
    }

    fn scalar_mul(self, scalar: &[u8; 32]) -> Point {
        let mut r = Point::IDENTITY;
        let mut base = self;
        for byte in scalar {
            for bit in 0..8 {
                if ((byte >> bit) & 1) == 1 {
                    r = r.add(base);
                }
                base = base.double();
            }
        }
        r
    }

    /// Checks whether `self == other` in projective coordinates (X1*Z2 == X2*Z1 && Y1*Z2 == Y2*Z1).
    fn equals(self, other: Point) -> bool {
        let x_eq = self.x.mul(other.z).sub(other.x.mul(self.z)).is_zero();
        let y_eq = self.y.mul(other.z).sub(other.y.mul(self.z)).is_zero();
        x_eq && y_eq
    }
}

/* ==========================================================================
   Scalar Modulo L = 2^252 + 27742317777372353535851937790883648493
   ========================================================================== */

/// Group order L in little-endian bytes.
const L_BYTES: [u8; 32] = [
    0xed, 0xd3, 0xf5, 0x5c, 0x1a, 0x63, 0x12, 0x58,
    0xd6, 0x9c, 0xf7, 0xa2, 0xde, 0xf9, 0xde, 0x14,
    0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
    0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x10,
];

/// Returns true iff little-endian 32-byte scalar `s` is strictly less than `L`.
fn is_canonical_scalar(s: &[u8; 32]) -> bool {
    for i in (0..32).rev() {
        if s[i] < L_BYTES[i] {
            return true;
        }
        if s[i] > L_BYTES[i] {
            return false;
        }
    }
    false
}

/// Reduces a 64-byte little-endian integer modulo L using schoolbook big-int reduction.
fn reduce_scalar_mod_l(input: &[u8; 64]) -> [u8; 32] {
    // Represent L as 4 x u64 little-endian limbs
    const L: [u64; 4] = [
        0x5812631a5cf5d3ed,
        0x14def9dea2f79cd6,
        0x0000000000000000,
        0x1000000000000000,
    ];

    // Bit-by-bit shift-and-subtract from MSB (bit 511) down to bit 0:
    // completely simple, exact, and impossible to overflow.
    let mut rem = [0u64; 5]; // 320 bits (enough to hold 2*L)
    for bit_idx in (0..512).rev() {
        // rem <<= 1
        let mut carry = ((input[bit_idx / 8] >> (bit_idx % 8)) & 1) as u64;
        for limb in &mut rem {
            let next_carry = *limb >> 63;
            *limb = (*limb << 1) | carry;
            carry = next_carry;
        }
        // If rem >= L, rem -= L
        let ge = if rem[4] > 0 {
            true
        } else {
            let mut cmp = core::cmp::Ordering::Equal;
            for i in (0..4).rev() {
                if rem[i] != L[i] {
                    cmp = rem[i].cmp(&L[i]);
                    break;
                }
            }
            cmp != core::cmp::Ordering::Less
        };
        if ge {
            let mut borrow = 0u128;
            for i in 0..4 {
                let lhs = rem[i] as u128;
                let rhs = (L[i] as u128) + borrow;
                if lhs >= rhs {
                    rem[i] = (lhs - rhs) as u64;
                    borrow = 0;
                } else {
                    rem[i] = ((1u128 << 64) + lhs - rhs) as u64;
                    borrow = 1;
                }
            }
            rem[4] = rem[4].wrapping_sub(borrow as u64);
        }
    }

    let mut out = [0u8; 32];
    for i in 0..4 {
        out[i * 8..(i + 1) * 8].copy_from_slice(&rem[i].to_le_bytes());
    }
    out
}

/// Returns `true` if `p` is a small-order point on Ed25519 (order dividing the cofactor 8).
fn is_small_order(p: Point) -> bool {
    p.double().double().double().equals(Point::IDENTITY)
}

/// Verifies an RFC 8032 Ed25519 signature over `message`.
///
/// Enforces strict canonical encoding of `public_key`, `R`, and `S < L`, and rejects
/// small-order public keys and nonce points `R` to prevent signature malleability and
/// cofactor forgery.
pub fn ed25519_verify(public_key: &[u8; 32], message: &[u8], signature: &[u8; 64]) -> bool {
    let r_bytes: &[u8; 32] = match signature[0..32].try_into() {
        Ok(b) => b,
        Err(_) => return false,
    };
    let s_bytes: &[u8; 32] = match signature[32..64].try_into() {
        Ok(b) => b,
        Err(_) => return false,
    };

    if !is_canonical_scalar(s_bytes) {
        return false;
    }

    let Some(a_point) = Point::decompress(public_key) else {
        return false;
    };
    if is_small_order(a_point) {
        return false;
    }
    let Some(r_point) = Point::decompress(r_bytes) else {
        return false;
    };
    if is_small_order(r_point) {
        return false;
    }

    let h_digest = sha512_bytes(&[r_bytes, public_key, message]);
    let k = reduce_scalar_mod_l(&h_digest);

    let b_point = Point::basepoint();
    let sb = b_point.scalar_mul(s_bytes);
    let ka = a_point.scalar_mul(&k);
    let r_plus_ka = r_point.add(ka);

    // Cofactorless check [8](sB - R - kA) == O (RFC 8032 §5.1.7) with small-order A/R rejected above.
    let diff = sb.add(r_plus_ka.neg());
    let check = diff.double().double().double();
    check.equals(Point::IDENTITY)
}

/// Decodes a hex string into a fixed-length byte array.
pub fn decode_hex_exact<const N: usize>(hex: &str) -> Option<[u8; N]> {
    let trimmed = hex.trim();
    if trimmed.len() != N * 2 {
        return None;
    }
    let bytes = trimmed.as_bytes();
    let mut out = [0u8; N];
    for i in 0..N {
        let hi = hex_nibble(bytes[i * 2])?;
        let lo = hex_nibble(bytes[i * 2 + 1])?;
        out[i] = (hi << 4) | lo;
    }
    Some(out)
}

fn hex_nibble(b: u8) -> Option<u8> {
    match b {
        b'0'..=b'9' => Some(b - b'0'),
        b'a'..=b'f' => Some(b - b'a' + 10),
        b'A'..=b'F' => Some(b - b'A' + 10),
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rfc8032_test_vector_1_empty_message() {
        let pk: [u8; 32] = decode_hex_exact(
            "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a",
        )
        .unwrap();
        let sig: [u8; 64] = decode_hex_exact(
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e06522490155\
             5fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b",
        )
        .unwrap();
        assert!(ed25519_verify(&pk, b"", &sig));
        assert!(!ed25519_verify(&pk, b"a", &sig));
    }

    #[test]
    fn rfc8032_test_vector_2_one_byte_message() {
        let pk: [u8; 32] = decode_hex_exact(
            "3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c",
        )
        .unwrap();
        let sig: [u8; 64] = decode_hex_exact(
            "92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da\
             085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00",
        )
        .unwrap();
        assert!(ed25519_verify(&pk, &[0x72], &sig));
        let mut bad_sig = sig;
        bad_sig[0] ^= 0x01;
        assert!(!ed25519_verify(&pk, &[0x72], &bad_sig));
    }

    #[test]
    fn rfc8032_test_vector_3_two_byte_message() {
        let pk: [u8; 32] = decode_hex_exact(
            "fc51cd8e6218a1a38da47ed00230f0580816ed13ba3303ac5deb911548908025",
        )
        .unwrap();
        let sig: [u8; 64] = decode_hex_exact(
            "6291d657deec24024827e69c3abe01a30ce548a284743a445e3680d7db5ac3ac\
             18ff9b538d16f290ae67f760984dc6594a7c15e9716ed28dc027beceea1ec40a",
        )
        .unwrap();
        assert!(ed25519_verify(&pk, &[0xaf, 0x82], &sig));
    }

    #[test]
    fn rejects_non_canonical_s_malleability() {
        let pk: [u8; 32] = decode_hex_exact(
            "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a",
        )
        .unwrap();
        let mut sig: [u8; 64] = decode_hex_exact(
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e06522490155\
             5fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b",
        )
        .unwrap();
        // Add L to S (making S >= L)
        let mut carry = 0u16;
        for i in 0..32 {
            let sum = (sig[32 + i] as u16) + (L_BYTES[i] as u16) + carry;
            sig[32 + i] = (sum & 0xff) as u8;
            carry = sum >> 8;
        }
        assert!(!ed25519_verify(&pk, b"", &sig));
    }
}
