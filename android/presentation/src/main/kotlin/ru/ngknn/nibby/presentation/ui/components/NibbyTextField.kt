package ru.ngknn.nibby.presentation.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import ru.ngknn.nibby.presentation.ui.theme.LocalNibbyErrorText
import ru.ngknn.nibby.presentation.ui.theme.NibbyBorderWidth
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing
import ru.ngknn.nibby.presentation.ui.theme.NibbyTextStyles

/** Однострочное поле с подписью, сообщением об ошибке и преобразованием отображаемого текста */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NibbyTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    compact: Boolean = false,
    focusRequester: FocusRequester? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val interactionSource = remember { MutableInteractionSource() }
    val errorColor = LocalNibbyErrorText.current
    val isError = errorText != null
    val message = errorText ?: supportingText
    val fieldColors =
        OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.surface,
            unfocusedContainerColor = colors.surface,
            disabledContainerColor = colors.surface,
            errorContainerColor = colors.surface,
            focusedBorderColor = colors.primary,
            unfocusedBorderColor = if (compact) colors.outline else colors.primary,
            disabledBorderColor = colors.outline,
            errorBorderColor = colors.error,
        )
    val valueColor = if (enabled) colors.onSurface else colors.onSurfaceVariant
    val valueStyle = NibbyTextStyles.fieldValue

    Surface(modifier = modifier, color = if (compact) Color.Transparent else colors.surface, shape = shape) {
        Column(
            modifier =
                Modifier
                    .padding(if (compact) 0.dp else NibbySpacing.small),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (!compact) {
                Text(
                    text = label,
                    modifier = Modifier.heightIn(min = 20.dp).clearAndSetSemantics {},
                    style = NibbyTextStyles.fieldLabel,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .semantics {
                            contentDescription = label
                            errorText?.let { error(it) }
                        }.then(if (focusRequester == null) Modifier else Modifier.focusRequester(focusRequester)),
                enabled = enabled,
                singleLine = true,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                visualTransformation = visualTransformation,
                textStyle = valueStyle.copy(color = valueColor),
                cursorBrush = SolidColor(if (isError) colors.error else colors.primary),
                interactionSource = interactionSource,
                decorationBox = { innerTextField ->
                    OutlinedTextFieldDefaults.DecorationBox(
                        value = value,
                        innerTextField = innerTextField,
                        enabled = enabled,
                        singleLine = true,
                        visualTransformation = visualTransformation,
                        interactionSource = interactionSource,
                        isError = isError,
                        leadingIcon = leadingIcon,
                        trailingIcon = trailingIcon,
                        placeholder =
                            placeholder?.let {
                                { Text(text = it, color = colors.onSurfaceVariant, style = valueStyle) }
                            },
                        colors = fieldColors,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = NibbySpacing.small),
                        container = {
                            OutlinedTextFieldDefaults.Container(
                                enabled = enabled,
                                isError = isError,
                                interactionSource = interactionSource,
                                colors = fieldColors,
                                shape = shape,
                                unfocusedBorderThickness = if (isError) 2.dp else NibbyBorderWidth,
                            )
                        },
                    )
                },
            )
            if (message != null) {
                Text(
                    text = message,
                    modifier =
                        if (isError) {
                            Modifier.clearAndSetSemantics {}
                        } else {
                            Modifier
                        },
                    color = if (isError) errorColor else colors.onSurfaceVariant,
                    style = NibbyTextStyles.fieldNote,
                )
            }
        }
    }
}
