package ru.ngknn.nibby.presentation.inventory

import androidx.compose.foundation.Image
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import ru.ngknn.nibby.presentation.R
import java.util.Locale

internal fun productPicture(name: String): Int {
    val first =
        name
            .trim()
            .takeWhile(Char::isLetter)
            .lowercase(Locale.ROOT)
            .replace('ё', 'е')
    return when (first) {
        "молоко", "milk" -> R.drawable.nibby_product_milk
        "яйцо", "яйца", "egg", "eggs" -> R.drawable.nibby_product_eggs
        "сыр", "cheese" -> R.drawable.nibby_product_cheese
        "помидор", "помидоры", "томат", "томаты", "tomato", "tomatoes" -> R.drawable.nibby_product_tomato
        "яблоко", "яблоки", "apple", "apples" -> R.drawable.nibby_product_apple
        "йогурт", "yogurt", "yoghurt" -> R.drawable.nibby_product_yogurt
        "сок", "juice" -> R.drawable.nibby_product_juice
        "хлеб", "bread" -> R.drawable.nibby_product_bread
        "макароны", "pasta", "spaghetti" -> R.drawable.nibby_product_pasta
        else -> R.drawable.nibby_ic_package
    }
}

@Composable
internal fun ProductPicture(
    name: String,
    modifier: Modifier = Modifier,
) {
    val asset = productPicture(name)
    Image(
        painterResource(asset),
        null,
        modifier,
        colorFilter = if (asset == R.drawable.nibby_ic_package) ColorFilter.tint(MaterialTheme.colorScheme.primary) else null,
    )
}
