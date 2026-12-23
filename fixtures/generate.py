"""Generate 30 synthetic, non-customer OCR cards for local evaluation."""
import json
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).parent
OUT = ROOT / "generated"
OUT.mkdir(exist_ok=True)
businesses = json.loads((ROOT / "businesses.json").read_text())
variants = ["clean", "dark", "small", "rotated", "low-contrast"]
metadata = []
for business in businesses:
    for variant in variants:
        size = 31 if variant == "small" else 40
        font = ImageFont.load_default(size=size)
        background = "#21302b" if variant == "dark" else "#f7f5eb"
        foreground = "#f9f8ef" if variant == "dark" else ("#909080" if variant == "low-contrast" else "#202821")
        image = Image.new("RGB", (1200, 500), background)
        draw = ImageDraw.Draw(image)
        lines = [f"Business name: {business['name']}", f"Industry: {business['industry']}",
                 "Services: " + ", ".join(business["services"]),
                 "Email: " + business["email"], "Phone: " + business["phone"]]
        for index, line in enumerate(lines):
            draw.text((45, 35 + index * 80), line, font=font, fill=foreground)
        if variant == "rotated":
            image = image.rotate(4, resample=Image.Resampling.BICUBIC, expand=True, fillcolor=background)
        filename = business["name"].lower().replace(" ", "-") + "-" + variant + ".png"
        image.save(OUT / filename)
        metadata.append({"image": filename, "variant": variant, "expected": business})
(OUT / "manifest.json").write_text(json.dumps(metadata, indent=2) + "\n")
unlabeled=Image.new("RGB", (1200, 520), "#f8f7ef")
draw=ImageDraw.Draw(unlabeled)
font=ImageFont.load_default(size=42)
for index,line in enumerate(["Cedar and Stone Landscaping", "Garden Design and Lawn Care", "cedar@example.com", "510-555-0148"]):
    draw.text((55,45+index*100),line,font=font,fill="#162b21")
unlabeled.save(OUT / "unlabeled-card.png")
print(f"Generated {len(metadata)} evaluation cards and one unlabeled scan fixture in {OUT}")
