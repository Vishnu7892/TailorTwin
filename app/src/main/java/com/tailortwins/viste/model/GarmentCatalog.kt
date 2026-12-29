package com.tailortwins.viste.model

import java.io.Serializable

data class GarmentCatalogItem(
    val id: String,
    val name: String,
    val section: String,
    val category: GarmentCategory,
    val description: String,
    val baseStitchingPrice: Double,
    val estimatedMetres: Double,
    val badgeColorHex: String
) : Serializable

object GarmentCatalog {

    val allSections = listOf("All", "Men", "Women", "Children", "Other")

    val items: List<GarmentCatalogItem> = listOf(
        // MEN
        GarmentCatalogItem("men_formal_shirt", "Formal Shirts", "Men", GarmentCategory.SHIRT, "Crisp office collar & cuff tailored shirt", 650.0, 2.2, "#2563EB"),
        GarmentCatalogItem("men_casual_shirt", "Casual Shirts", "Men", GarmentCategory.SHIRT, "Relaxed everyday button-down shirt", 600.0, 2.2, "#3B82F6"),
        GarmentCatalogItem("men_full_sleeve", "Full-Sleeve Shirts", "Men", GarmentCategory.SHIRT, "Full sleeve tailored shirt with custom cuffs", 650.0, 2.4, "#1D4ED8"),
        GarmentCatalogItem("men_half_sleeve", "Half-Sleeve Shirts", "Men", GarmentCategory.SHIRT, "Summer half-sleeve shirt fit", 550.0, 1.9, "#0284C7"),
        GarmentCatalogItem("men_tshirt", "T-Shirts", "Men", GarmentCategory.SHIRT, "Custom tailored knit crew or V-neck tee", 450.0, 1.6, "#0EA5E9"),
        GarmentCatalogItem("men_polo", "Polo Shirts", "Men", GarmentCategory.SHIRT, "Ribbed collar polo placket tailoring", 550.0, 1.8, "#0369A1"),
        GarmentCatalogItem("men_pants", "Pants", "Men", GarmentCategory.TROUSERS, "Custom waist, rise, and tapered leg fit", 750.0, 1.3, "#1E293B"),
        GarmentCatalogItem("men_trousers", "Trousers", "Men", GarmentCategory.TROUSERS, "Pleated or flat-front formal trousers", 850.0, 1.3, "#334155"),
        GarmentCatalogItem("men_jeans", "Jeans", "Men", GarmentCategory.TROUSERS, "Denim tailored straight or slim jeans", 950.0, 1.4, "#1E3A8A"),
        GarmentCatalogItem("men_shorts", "Shorts", "Men", GarmentCategory.TROUSERS, "Tailored casual or knee-length shorts", 500.0, 0.9, "#475569"),
        GarmentCatalogItem("men_kurta", "Kurta", "Men", GarmentCategory.KURTA_PYJAMA, "Festive or cotton straight kurta & pyjama", 900.0, 2.8, "#D97706"),
        GarmentCatalogItem("men_sherwani", "Sherwani", "Men", GarmentCategory.KURTA_PYJAMA, "Wedding ceremonial structured sherwani", 3500.0, 4.0, "#B45309"),
        GarmentCatalogItem("men_blazer", "Blazer", "Men", GarmentCategory.BLAZER, "Canvas-lined tailored single/double breast blazer", 2800.0, 2.5, "#0F172A"),
        GarmentCatalogItem("men_suit", "Suit", "Men", GarmentCategory.SHIRT, "Two-piece or three-piece tailored formal suit", 4500.0, 3.5, "#1E293B"),
        GarmentCatalogItem("men_waistcoat", "Waistcoat", "Men", GarmentCategory.SHIRT, "Nehru jacket or tailored vest waistcoat", 1400.0, 1.5, "#B45309"),
        GarmentCatalogItem("men_dhoti", "Dhoti", "Men", GarmentCategory.KURTA_PYJAMA, "Ready-to-wear pleated traditional dhoti", 650.0, 3.5, "#D97706"),
        GarmentCatalogItem("men_traditional", "Traditional Clothing", "Men", GarmentCategory.KURTA_PYJAMA, "Bespoke ethnic menswear set", 1600.0, 3.5, "#92400E"),

        // WOMEN
        GarmentCatalogItem("women_saree_blouse", "Saree Blouse", "Women", GarmentCategory.BLOUSE, "Classic darted saree blouse with custom neck", 650.0, 1.0, "#DB2777"),
        GarmentCatalogItem("women_normal_blouse", "Normal Blouse", "Women", GarmentCategory.BLOUSE, "Daily-wear lined cotton blouse", 500.0, 0.9, "#EC4899"),
        GarmentCatalogItem("women_designer_blouse", "Designer Blouse", "Women", GarmentCategory.BLOUSE, "Backless, boat-neck, or Maggam designer blouse", 1200.0, 1.2, "#BE185D"),
        GarmentCatalogItem("women_bridal_blouse", "Bridal Blouse", "Women", GarmentCategory.BLOUSE, "Bridal structured blouse with embroidery space", 2400.0, 1.2, "#9D174D"),
        GarmentCatalogItem("women_padded_blouse", "Padded Blouse", "Women", GarmentCategory.BLOUSE, "Princess-cut padded contoured blouse", 1100.0, 1.1, "#E11D48"),
        GarmentCatalogItem("women_kurti", "Kurti", "Women", GarmentCategory.SALWAR_CHURIDAR, "A-line or straight tailored daily kurti", 650.0, 2.3, "#7C3AED"),
        GarmentCatalogItem("women_salwar_kameez", "Salwar Kameez", "Women", GarmentCategory.SALWAR_CHURIDAR, "Top kameez & Patiala/straight salwar", 1100.0, 4.2, "#6D28D9"),
        GarmentCatalogItem("women_churidar", "Churidar", "Women", GarmentCategory.SALWAR_CHURIDAR, "Fitted kameez with churidar gathers", 1150.0, 4.5, "#5B21B6"),
        GarmentCatalogItem("women_anarkali", "Anarkali", "Women", GarmentCategory.DRESS, "Floor-length flared panel Anarkali gown", 1900.0, 5.5, "#9333EA"),
        GarmentCatalogItem("women_palazzo", "Palazzo", "Women", GarmentCategory.SKIRT_LEHENGA, "Wide-leg flowy palazzo pants", 600.0, 2.2, "#A855F7"),
        GarmentCatalogItem("women_leggings", "Leggings", "Women", GarmentCategory.TROUSERS, "Comfort-fit stretch or churidar leggings", 450.0, 1.5, "#8B5CF6"),
        GarmentCatalogItem("women_skirt", "Skirt", "Women", GarmentCategory.SKIRT_LEHENGA, "Pleated, circular, or A-line skirt", 850.0, 2.5, "#C026D3"),
        GarmentCatalogItem("women_lehenga", "Lehenga", "Women", GarmentCategory.SKIRT_LEHENGA, "Bridal or festive paneled lehenga with can-can", 3200.0, 5.5, "#A21CAF"),
        GarmentCatalogItem("women_gown", "Gown", "Women", GarmentCategory.DRESS, "Evening or reception contoured gown", 2600.0, 4.8, "#BE123C"),
        GarmentCatalogItem("women_frock", "Frock", "Women", GarmentCategory.DRESS, "Gathered waist casual or party frock", 1100.0, 3.0, "#F43F5E"),
        GarmentCatalogItem("women_dress", "Dress", "Women", GarmentCategory.DRESS, "Midi, maxi, or wrap custom dress", 1400.0, 3.0, "#E11D48"),
        GarmentCatalogItem("women_jacket", "Jacket", "Women", GarmentCategory.BLAZER, "Cropped ethnic or tailored blazer jacket", 1600.0, 2.0, "#0F766E"),
        GarmentCatalogItem("women_suit", "Women's Suit", "Women", GarmentCategory.SHIRT, "Tailored blazer & trouser power suit", 3400.0, 3.4, "#115E59"),

        // CHILDREN
        GarmentCatalogItem("kids_shirts", "Kids Shirts", "Children", GarmentCategory.SHIRT, "Soft breathable tailored kids shirt", 400.0, 1.3, "#059669"),
        GarmentCatalogItem("kids_pants", "Kids Pants", "Children", GarmentCategory.TROUSERS, "Adjustable waist kids trousers/pants", 450.0, 1.1, "#10B981"),
        GarmentCatalogItem("kids_dresses", "Kids Dresses", "Children", GarmentCategory.DRESS, "Comfortable kids everyday or birthday dress", 700.0, 2.0, "#0D9488"),
        GarmentCatalogItem("kids_frocks", "Kids Frocks", "Children", GarmentCategory.DRESS, "Layered net or cotton flared frock", 800.0, 2.4, "#14B8A6"),
        GarmentCatalogItem("kids_school_uniform", "Kids School Uniform", "Children", GarmentCategory.CUSTOM, "Durable school uniform shirt & shorts/skirt", 550.0, 2.0, "#047857"),
        GarmentCatalogItem("kids_party_wear", "Kids Party Wear", "Children", GarmentCategory.DRESS, "Festive embroidered suit or gown for kids", 1200.0, 2.6, "#0F766E"),
        GarmentCatalogItem("kids_traditional", "Kids Traditional Clothing", "Children", GarmentCategory.KURTA_PYJAMA, "Pattu pavadai or kids kurta-dhoti set", 950.0, 2.4, "#D97706"),

        // OTHER
        GarmentCatalogItem("other_school", "School Uniforms", "Other", GarmentCategory.CUSTOM, "Stitched-to-measure school uniform sets", 600.0, 2.5, "#475569"),
        GarmentCatalogItem("other_college", "College Uniforms", "Other", GarmentCategory.CUSTOM, "Collegiate formal shirts, trousers & coats", 850.0, 3.0, "#334155"),
        GarmentCatalogItem("other_office", "Office Uniforms", "Other", GarmentCategory.SHIRT, "Tailored corporate shirt & trousers set", 1100.0, 3.2, "#1E293B"),
        GarmentCatalogItem("other_corporate", "Corporate Uniforms", "Other", GarmentCategory.SHIRT, "Branded corporate blazers & hospitality wear", 1800.0, 3.2, "#0F172A"),
        GarmentCatalogItem("other_wedding", "Wedding Garments", "Other", GarmentCategory.DRESS, "Custom wedding trousseau tailoring", 3800.0, 5.0, "#B45309"),
        GarmentCatalogItem("other_festival", "Festival Clothing", "Other", GarmentCategory.KURTA_PYJAMA, "Diwali, Eid & seasonal ethnic stitching", 1300.0, 3.5, "#D97706"),
        GarmentCatalogItem("other_bridal", "Bridal Clothing", "Other", GarmentCategory.BLOUSE, "Heavy zardosi, bridal lehenga & blouse work", 4500.0, 5.5, "#9D174D"),
        GarmentCatalogItem("other_custom", "Custom Clothing Request", "Other", GarmentCategory.CUSTOM, "Any custom pattern or garment design request", 900.0, 2.5, "#2563EB")
    )

    fun filter(section: String, query: String): List<GarmentCatalogItem> {
        val q = query.trim().lowercase()
        return items.filter { item ->
            val matchSec = section.equals("All", true) || item.section.equals(section, true)
            val matchQuery = q.isEmpty() ||
                item.name.lowercase().contains(q) ||
                item.section.lowercase().contains(q) ||
                item.description.lowercase().contains(q)
            matchSec && matchQuery
        }
    }
}
