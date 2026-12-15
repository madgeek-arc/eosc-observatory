<#import "layout.ftlh" as layout>
<@layout.email title="Invitation" button="Accept invitation"
    finePrint="You received this email because someone invited you to the EOSC Observatory. If you were not expecting it, you can ignore it.">
    <@layout.headline>
        <b>${inviter}</b> has invited you to join <b>${groupName}</b> as <b>${role}</b>.
    </@layout.headline>
    <@layout.detail>
        <p style="margin: 0;">Accept the invitation while signed in with this email address. It is valid until <b>${expiresAt}</b>.</p>
    </@layout.detail>
</@layout.email>
