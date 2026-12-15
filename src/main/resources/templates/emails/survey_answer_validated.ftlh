<#import "layout.ftlh" as layout>
<@layout.email title="Survey Answer Validated" button="Review answer"
    finePrint="You received this notification because you are a member of a Coordinator or Administrator group for this survey type.">
    <@layout.headline>
        <b>${stakeholderName}</b> has validated their answer for <b>${surveyName}</b>.
        It is now ready for review.
    </@layout.headline>
    <@layout.detail>
        <p style="margin: 0;">Validated by: <b>${validatedBy}</b></p>
        <p style="margin: 0;">Validated on: <b>${date}</b></p>
    </@layout.detail>
</@layout.email>
