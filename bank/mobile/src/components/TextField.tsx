import { StyleSheet, Text, TextInput, type TextInputProps, View } from 'react-native';
import { colors, ui } from '@/theme/tokens';

export function TextField({ label, ...props }: TextInputProps & { label: string }) {
  return <View style={ui.row}>
    <Text style={ui.body}>{label}</Text>
    <TextInput accessibilityLabel={label} placeholderTextColor={colors.muted}
      autoCapitalize="none" autoCorrect={false} {...props} style={[styles.input, props.style]} />
  </View>;
}

const styles = StyleSheet.create({
  input: { minHeight: 54, borderRadius: 12, borderWidth: 1, borderColor: colors.border,
    backgroundColor: colors.surface, color: colors.text, padding: 14, fontSize: 16 },
});
