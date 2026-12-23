const form = document.getElementById('lead-form');
form?.addEventListener('submit', async (event) => {
  event.preventDefault();
  const message = document.getElementById('form-message');
  const values = Object.fromEntries(new FormData(form).entries());
  if (!values.email && !values.phone) { message.textContent = 'Please add an email or phone number.'; return; }
  const button = form.querySelector('button');
  button.disabled = true;
  try {
    const response = await fetch('/api/public/' + encodeURIComponent(form.dataset.slug) + '/leads', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(values) });
    if (!response.ok) throw new Error('Unable to send');
    form.reset(); message.textContent = 'Thanks! Your inquiry has been sent.';
  } catch { message.textContent = 'We couldn’t send your inquiry. Please try again.'; }
  finally { button.disabled = false; }
});
