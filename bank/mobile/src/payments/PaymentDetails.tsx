import copy from '@/content/en.json';
import { Text, View } from 'react-native';
import type { PaymentPreview } from '@/services/contracts';
import { ui } from '@/theme/tokens';

export function PaymentDetails({ preview }: { preview: PaymentPreview }) {
  const rows = [
    [copy.payment.recipient, preview.recipientName], [copy.payment.recipientAccount, preview.recipientAccount],
    [copy.payment.purpose, preview.purpose], [copy.payment.reference, preview.reference], [copy.payment.payerAccount, preview.payerAccount],
  ];
  return <View style={ui.card}>
    <Text style={ui.muted}>{copy.payment.amount}</Text>
    <Text style={ui.amount}>{preview.amount} {preview.currency}</Text>
    {rows.map(([label, value]) => <View key={label} style={ui.row}>
      <Text style={ui.muted}>{label}</Text><Text selectable style={ui.body}>{value}</Text>
    </View>)}
  </View>;
}
