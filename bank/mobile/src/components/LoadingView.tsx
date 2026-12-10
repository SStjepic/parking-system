import copy from '@/content/sr.json';
import { ActivityIndicator, Text, View } from 'react-native';
import { colors, ui } from '@/theme/tokens';

export function LoadingView({ message = copy.common.loading }: { message?: string }) {
  return <View style={{ padding: 32, gap: 16, alignItems: 'center' }}>
    <ActivityIndicator size="large" color={colors.primary} />
    <Text style={ui.subtitle}>{message}</Text>
  </View>;
}
