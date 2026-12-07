import { StyleSheet } from 'react-native';

export const colors = {
  background: '#F4F6FA', surface: '#FFFFFF', text: '#16243A', muted: '#53627A',
  primary: '#2454D6', primarySoft: '#EAF0FF', border: '#DBE2ED',
  danger: '#A52B35', dangerSoft: '#FFF0F0', success: '#16704A', warning: '#805600',
};

export const ui = StyleSheet.create({
  title: { fontSize: 30, fontWeight: '700', color: colors.text, letterSpacing: -0.7 },
  subtitle: { fontSize: 16, color: colors.muted, lineHeight: 24 },
  heading: { fontSize: 19, fontWeight: '600', color: colors.text },
  body: { fontSize: 15, color: colors.text, lineHeight: 23 },
  muted: { fontSize: 13, color: colors.muted, lineHeight: 20 },
  card: { backgroundColor: colors.surface, borderRadius: 20, padding: 22, gap: 16,
    borderWidth: 1, borderColor: colors.border },
  amount: { fontSize: 36, fontWeight: '700', color: colors.text, letterSpacing: -1 },
  row: { gap: 4 },
});
