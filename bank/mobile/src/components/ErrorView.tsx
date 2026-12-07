import copy from '@/content/en.json';
import { StyleSheet, Text, View } from 'react-native';
import { Button } from './Button';
import { colors } from '@/theme/tokens';

export function ErrorView({ message, onRetry }: { message: string | null; onRetry?: () => void }) {
  if (!message) return null;
  return <View accessibilityRole="alert" style={styles.box}>
    <Text style={styles.message}>{message}</Text>
    {onRetry && <Button title={copy.common.retry} onPress={onRetry} secondary />}
  </View>;
}

const styles = StyleSheet.create({
  box: { padding: 16, borderRadius: 12, backgroundColor: colors.dangerSoft, gap: 12 },
  message: { color: colors.danger, fontSize: 14, lineHeight: 21 },
});
