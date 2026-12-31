export function deferred() {
  let resolve, reject
  const promise = new Promise((yes, no) => { resolve = yes; reject = no })
  return { promise, resolve, reject }
}

export function button(wrapper, text) {
  const found = wrapper.findAll('button').find(item => item.text() === text)
  if (!found) throw new Error('Button not found: ' + text)
  return found
}

export const source = { source: 'oci-access.md', index: 0, text: '演示资料，不是真实客户信息。' }
export const draft = {
  draftId: 'DRAFT-11111111-1111-4111-8111-111111111111',
  status: 'PENDING_CONFIRMATION', customerId: 'DEMO001', service: 'OCI技术咨询',
  appointmentDate: '2026-10-08', timeZone: 'Australia/Melbourne', session: null,
}
export const appointmentId = 'DEMO-22222222-2222-4222-8222-222222222222'
export const session = {
  sessionId: 'session-1', specialistId: 'specialist-1', specialistName: '演示顾问甲',
  slotId: 'morning', slotName: '上午', startTime: '09:00:00', endTime: '12:00:00',
  appointmentDate: '2026-10-08', referenceRemaining: 5, sessionRemaining: 5,
  totalCapacity: 5, dailyRemaining: 20, activeAppointmentCount: 0,
  bookingStatus: 'AVAILABLE', releaseStatus: 'RELEASED', bookable: true,
  releaseAt: '2026-10-07T08:00:00+08:00',
}
export const schedules = {
  status: 'DEMO_DATA', customerId: 'DEMO001', service: 'OCI技术咨询',
  timeZone: 'Australia/Melbourne', businessDate: '2026-10-07', bookingEnabled: true,
  sessions: [session],
}
