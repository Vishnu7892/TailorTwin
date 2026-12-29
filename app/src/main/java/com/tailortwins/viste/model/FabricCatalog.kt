package com.tailortwins.viste.model

import java.io.Serializable

data class FabricCatalogItem(
    val id: String,
    val name: String,
    val description: String,
    val colors: List<String>,
    val swatchHex: String,
    val pricePerMetre: Double,
    val available: Boolean = true
) : Serializable

object FabricCatalog {

    val supplyModes = listOf(
        "Supplied by Tailor",
        "Supplied by Customer",
        "Custom Fabric Request"
    )

    val fabrics: List<FabricCatalogItem> = listOf(
        FabricCatalogItem("cotton", "Cotton", "Soft everyday breathable woven cotton", listOf("White", "Ivory", "Sky Blue", "Navy", "Beige"), "#E2E8F0", 240.0),
        FabricCatalogItem("pure_cotton", "Pure Cotton", "100% combed handloom pure cotton for tropical comfort", listOf("Off-White", "Mustard", "Olive", "Coral"), "#FEF3C7", 320.0),
        FabricCatalogItem("linen", "Linen", "Crisp natural flax linen ideal for shirts and kurtas", listOf("Sand", "Charcoal", "Sage", "White"), "#D6D3D1", 580.0),
        FabricCatalogItem("silk", "Silk", "Pure mulberry/Kanjivaram lustre silk for blouses & bridal", listOf("Crimson", "Royal Gold", "Emerald", "Magenta"), "#FDE68A", 950.0),
        FabricCatalogItem("cotton_silk", "Cotton Silk", "Rich sheen blend of cotton comfort and silk drape", listOf("Peacock Blue", "Maroon", "Peach", "Ivory"), "#FBCFE8", 480.0),
        FabricCatalogItem("polyester", "Polyester", "Wrinkle-resistant easy-care suiting and uniform fabric", listOf("Navy", "Black", "Grey", "Maroon"), "#94A3B8", 220.0),
        FabricCatalogItem("rayon", "Rayon", "Fluid drapey viscose rayon for kurtis and palazzos", listOf("Teal", "Mustard", "Wine", "Black"), "#A5F3FC", 260.0),
        FabricCatalogItem("georgette", "Georgette", "Lightweight crinkled sheer drape for gowns & sarees", listOf("Blush Pink", "Lavender", "Emerald", "Black"), "#F5D0FE", 420.0),
        FabricCatalogItem("chiffon", "Chiffon", "Ultra-sheer soft floating drape for dupattas & dresses", listOf("Rose", "Mint", "Ivory", "Peach"), "#FED7AA", 390.0),
        FabricCatalogItem("velvet", "Velvet", "Plush royal micro-velvet for winter blouses & lehengas", listOf("Deep Maroon", "Bottle Green", "Navy", "Black"), "#881337", 780.0),
        FabricCatalogItem("denim", "Denim", "Sturdy twill cotton denim for jackets and jeans", listOf("Indigo", "Washed Blue", "Black Denim"), "#1E3A8A", 460.0),
        FabricCatalogItem("wool", "Wool", "Fine worsted wool blend for formal blazers and suits", listOf("Charcoal", "Midnight Blue", "Camel", "Black"), "#334155", 1150.0),
        FabricCatalogItem("satin", "Satin", "Glossy smooth finish for evening gowns & blouse linings", listOf("Champagne", "Ruby", "Silver", "Black"), "#FDE047", 410.0),
        FabricCatalogItem("crepe", "Crepe", "Textured soft-fall crepe ideal for formal dresses", listOf("Plum", "Cobalt", "Ivory", "Rust"), "#C084FC", 370.0),
        FabricCatalogItem("khadi", "Khadi", "Handspun textured artisan cotton khadi", listOf("Natural Ecru", "Indigo", "Khaki"), "#E7E5E4", 350.0),
        FabricCatalogItem("organza", "Organza", "Crisp sheer silk-finish organza for sleeves & flares", listOf("Pastel Pink", "Powder Blue", "Ivory"), "#FCE7F3", 490.0),
        FabricCatalogItem("net", "Net", "Embroidered/plain tulle net for bridal flares & yokes", listOf("Champagne", "Red", "Ivory", "Mint"), "#E0E7FF", 360.0),
        FabricCatalogItem("custom", "Other / Custom Fabric", "Specify a custom fabric type or weave for your tailor", listOf("Custom Colour"), "#CBD5E1", 0.0)
    )
}

object GarmentCustomizationOptions {
    val neckDesigns = listOf("Round Neck", "V-Neck", "Boat Neck", "Sweetheart Neck", "Square Neck", "High Neck / Halter", "Deep U-Back", "Keyhole Back", "Custom")
    val collarDesigns = listOf("No Collar", "Classic Point Collar", "Mandarin / Chinese Collar", "Spread Collar", "Band Collar", "Button-Down Collar", "Shawl Lapel", "Notch Lapel")
    val sleeveStyles = listOf("Short Sleeve", "Elbow Sleeve", "Full Sleeve", "Half Sleeve", "Sleeveless", "Puff Sleeve", "Bell Sleeve", "3/4th Sleeve", "Cap Sleeve")
    val buttonDesigns = listOf("Matching Fabric Buttons", "Pearl Buttons", "Metal / Brass Buttons", "Wooden Buttons", "Hidden Placket", "Hook & Eye Closure", "Back Zip")
    val pocketStyles = listOf("No Pocket", "Single Chest Pocket", "Side Seam Pockets", "Welt Pocket", "Flap Pockets", "Hidden Coin Pocket")
    val cuffStyles = listOf("No Cuff", "Single Barrel Cuff", "French Cuff", "Cutaway Cuff", "Elasticated Cuff", "Border Piping Edge")
    val fittingStyles = listOf("Tailored Slim Fit", "Regular Comfort Fit", "Relaxed / Loose Fit", "Contoured Bridal Fit")
    val embroideryOptions = listOf("None", "Minimal Piping / Lace", "Zardosi / Handwork", "Aari / Maggam Embroidery", "Thread & Mirror Work", "Sequins Border", "Custom Border Design")
}
