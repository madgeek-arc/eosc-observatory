<#import "layout.ftlh" as layout>
<@layout.email title="Survey Closed" button="View survey">
    <@layout.headline>
        The survey <b>${surveyName}</b> is now closed.
    </@layout.headline>
    <@layout.detail>
        <p style="margin: 0;">Submission period closed: <b>${endDate}</b></p>
    </@layout.detail>
</@layout.email>
