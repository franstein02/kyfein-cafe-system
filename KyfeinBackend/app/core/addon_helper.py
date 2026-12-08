from decimal import Decimal
from typing import Optional

# Daftar tambahan harga add-on kanonis (berlaku seragam di QR Self-Order & POS Kasir)
ADDON_SURCHARGES = (
    ("extra syrup", Decimal("4000")),
    ("extra shot", Decimal("4000")),
    ("tambah nasi", Decimal("5000")),
    ("extra telur", Decimal("4000")),
    ("extra sambal", Decimal("2000")),
)


def hitung_tambahan_addon(catatan: Optional[str]) -> Decimal:
    """
    Hitung tambahan harga per 1 porsi dari catatan varian/add-on kanonis.
    Contoh: 'Ice, Less Sugar, Extra Shot (+4000)' -> Decimal('4000').
    """
    if not catatan:
        return Decimal("0")
    low = catatan.lower()
    total = Decimal("0")
    for keyword, price in ADDON_SURCHARGES:
        if keyword in low:
            total += price
    return total
