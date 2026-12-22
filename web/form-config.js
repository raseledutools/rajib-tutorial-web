import { initializeApp } from "https://www.gstatic.com/firebasejs/11.6.1/firebase-app.js";
import { getAuth, signInAnonymously } from "https://www.gstatic.com/firebasejs/11.6.1/firebase-auth.js";
import { getFirestore, collection, doc } from "https://www.gstatic.com/firebasejs/11.6.1/firebase-firestore.js";

const app = initializeApp({ apiKey: "AIzaSyDGd3KAo45UuqmeGFALziz_oKm3htEASHY", authDomain: "mywebtools-f8d53.firebaseapp.com", projectId: "mywebtools-f8d53" });
export const db = getFirestore(app);
export const authReady = signInAnonymously(getAuth(app)).catch(e => console.error('Auth', e));
const BASE = ['artifacts', 'rasel-mia-universal-sync', 'public', 'data'];
export const submissions = () => collection(db, ...BASE, 'rajib_form_submissions');
export const submissionDoc = id => doc(db, ...BASE, 'rajib_form_submissions', id);
export const configDoc = () => doc(db, ...BASE, 'rajib_form_config', 'fields_v2');

// locked = cannot be removed (every entry needs a name and a phone number)
export const DEFAULT_FIELDS = [
  { key: 'nameEn', label: 'শিক্ষার্থীর নাম', type: 'text', required: true, locked: true },
  { key: 'phone', label: 'মোবাইল নম্বর', type: 'tel', required: true, locked: true },
  { key: 'whatsapp', label: 'WhatsApp নম্বর (যদি আলাদা হয়)', type: 'tel', required: false },
  { key: 'course', label: 'ডিপার্টমেন্ট', type: 'text', required: true },
  { key: 'subject', label: 'Subject Selection', type: 'checkbox', required: true,
    options: ['AC Machine', 'Digital Electronics', 'Control System', 'Transient', 'Measurement', 'Dependent Source', 'Telecommunication'] }
];
export const fieldsFrom = snap => { const d = snap.exists() ? snap.data() : null; return d && Array.isArray(d.list) && d.list.length ? d.list : DEFAULT_FIELDS; };
export const esc = s => String(s == null ? '' : s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
