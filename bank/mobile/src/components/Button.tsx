import { ActivityIndicator, Pressable, StyleSheet, Text } from 'react-native';
import { colors } from '@/theme/tokens';

type Props = { title: string; onPress: () => void; loading?: boolean; disabled?: boolean; secondary?: boolean };

export function Button({ title, onPress, loading = false, disabled = false, secondary = false }: Props) {
  return (
    <Pressable accessibilityRole="button" accessibilityState={{ disabled: disabled || loading, busy: loading }}
      disabled={disabled || loading} onPress={onPress}
      style={({ pressed }) => [styles.button, secondary && styles.secondary, (disabled || loading || pressed) && styles.dim]}>
      {loading && <ActivityIndicator color={secondary ? colors.primary : colors.surface} />}
      <Text style={[styles.label, secondary && styles.secondaryLabel]}>{title}</Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  button: { minHeight: 52, borderRadius: 14, backgroundColor: colors.primary,
    alignItems: 'center', justifyContent: 'center', padding: 14, flexDirection: 'row', gap: 10 },
  label: { color: colors.surface, fontWeight: '600', fontSize: 16, textAlign: 'center' },
  secondary: { backgroundColor: colors.primarySoft },
  secondaryLabel: { color: colors.primary },
  dim: { opacity: 0.6 },
});
